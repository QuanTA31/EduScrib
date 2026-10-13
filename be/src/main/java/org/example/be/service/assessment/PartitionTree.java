package org.example.be.service.assessment;

import org.example.be.entity.assessment.QuestionPartition;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * In-memory tree of one teacher's partitions (a teacher has at most a few hundred): paths, depth, inherited subject,
 * descendants and depth-first order. Partitions whose parent is missing (deleted) are treated as roots.
 */
public final class PartitionTree {

    /** Separator shown between partition names, e.g. "Toán 6 › Chương 1". */
    public static final String SEPARATOR = " › ";

    private final Map<Long, QuestionPartition> byId = new HashMap<>();
    private final Map<Long, List<QuestionPartition>> children = new HashMap<>();
    private final List<QuestionPartition> roots = new ArrayList<>();
    private final Map<Long, String> subjectNames;

    /**
     * Builds the tree from the teacher's active partitions.
     *
     * @param subjectNames subject id → name of the teacher's subjects
     */
    public PartitionTree(List<QuestionPartition> partitions, Map<Long, String> subjectNames) {
        this.subjectNames = subjectNames;
        Comparator<QuestionPartition> order = Comparator.comparingInt(QuestionPartition::getDisplayOrder)
                .thenComparing(QuestionPartition::getName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(QuestionPartition::getId);
        partitions.forEach(p -> byId.put(p.getId(), p));
        for (QuestionPartition p : partitions) {
            if (p.getParentId() != null && byId.containsKey(p.getParentId())) {
                children.computeIfAbsent(p.getParentId(), k -> new ArrayList<>()).add(p);
            } else {
                roots.add(p);
            }
        }
        roots.sort(order);
        children.values().forEach(list -> list.sort(order));
    }

    /** Whether the partition exists in the tree (active and owned by the teacher). */
    public boolean contains(Long id) {
        return id != null && byId.containsKey(id);
    }

    /** The partition, or null. */
    public QuestionPartition get(Long id) {
        return id == null ? null : byId.get(id);
    }

    /** Direct children in display order. */
    public List<QuestionPartition> childrenOf(Long id) {
        return id == null ? roots : children.getOrDefault(id, List.of());
    }

    /** Depth from the root: a root partition has depth 1. */
    public int depth(Long id) {
        int depth = 0;
        for (QuestionPartition p = get(id); p != null; p = parentOf(p)) {
            depth++;
        }
        return depth;
    }

    /** Height of the subtree below the partition: 1 for a leaf. */
    public int height(Long id) {
        int max = 0;
        for (QuestionPartition child : childrenOf(id)) {
            max = Math.max(max, height(child.getId()));
        }
        return max + 1;
    }

    /** Full name from the root, e.g. "Toán 6 › Chương 1 › Phân số"; null for a missing partition. */
    public String path(Long id) {
        List<String> names = new ArrayList<>();
        for (QuestionPartition p = get(id); p != null; p = parentOf(p)) {
            names.addFirst(p.getName());
        }
        return names.isEmpty() ? null : String.join(SEPARATOR, names);
    }

    /** Subject of the partition or of its nearest ancestor that has one. */
    public Long subjectId(Long id) {
        for (QuestionPartition p = get(id); p != null; p = parentOf(p)) {
            if (p.getSubjectId() != null) {
                return p.getSubjectId();
            }
        }
        return null;
    }

    /** Name of the inherited subject, or null. */
    public String subjectName(Long id) {
        Long subjectId = subjectId(id);
        return subjectId == null ? null : subjectNames.get(subjectId);
    }

    /** The partition and all partitions below it. */
    public Set<Long> selfAndDescendants(Long id) {
        Set<Long> result = new LinkedHashSet<>();
        if (contains(id)) {
            collect(id, result);
        }
        return result;
    }

    /** Whether {@code candidate} is {@code id} itself or below it (moving id under candidate would make a cycle). */
    public boolean isSelfOrDescendant(Long id, Long candidate) {
        return selfAndDescendants(id).contains(candidate);
    }

    /** All partitions in depth-first display order (parents before their children). */
    public List<QuestionPartition> depthFirst() {
        List<QuestionPartition> result = new ArrayList<>();
        roots.forEach(r -> walk(r, result));
        return result;
    }

    /** Parent in the tree, or null for a root. */
    private QuestionPartition parentOf(QuestionPartition p) {
        return p.getParentId() == null ? null : byId.get(p.getParentId());
    }

    /** Adds the partition id and its descendants' ids. */
    private void collect(Long id, Set<Long> into) {
        into.add(id);
        childrenOf(id).forEach(c -> collect(c.getId(), into));
    }

    /** Depth-first walk appending the partition then its children. */
    private void walk(QuestionPartition p, List<QuestionPartition> into) {
        into.add(p);
        childrenOf(p.getId()).forEach(c -> walk(c, into));
    }

    /** Index of partition id → name (for messages). */
    public Map<Long, String> names() {
        Map<Long, String> names = new HashMap<>();
        byId.forEach((id, p) -> names.put(id, p.getName()));
        return names;
    }
}
