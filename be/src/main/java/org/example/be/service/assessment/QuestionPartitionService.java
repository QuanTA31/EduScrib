package org.example.be.service.assessment;

import lombok.RequiredArgsConstructor;
import org.example.be.dto.assessment.AssessmentDtos.PartitionRequest;
import org.example.be.dto.assessment.AssessmentDtos.PartitionResponse;
import org.example.be.dto.assessment.AssessmentDtos.QuestionBankTreeResponse;
import org.example.be.entity.assessment.QuestionPartition;
import org.example.be.repository.assessment.QuestionPartitionRepository;
import org.example.be.repository.assessment.QuestionRepository;
import org.example.be.entity.classroom.Subject;
import org.example.be.repository.classroom.SubjectRepository;
import org.example.be.exception.ApiException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/** Partitions ("phân vùng") of a teacher's question bank: a folder tree, at most {@value #MAX_DEPTH} levels deep. */
@Service
@RequiredArgsConstructor
public class QuestionPartitionService {

    public static final int MAX_DEPTH = 5;

    private final QuestionPartitionRepository partitionRepository;
    private final QuestionRepository questionRepository;
    private final SubjectRepository subjectRepository;
    private final JdbcClient jdbc;

    /** Question counts of one partition (or of the "not filed" bucket). */
    private record Counts(long total, long missing) {
    }

    /** The teacher's partition tree (active partitions only) with subject names. */
    @Transactional(readOnly = true)
    public PartitionTree tree(Long teacherId) {
        Map<Long, String> subjects = subjectRepository.findByTeacherIdAndDeletedAtIsNullOrderBySubjectName(teacherId).stream()
                .collect(Collectors.toMap(Subject::getId, Subject::getSubjectName));
        return new PartitionTree(partitionRepository.findByTeacherIdAndDeletedAtIsNullOrderByDisplayOrderAscNameAsc(teacherId),
                subjects);
    }

    /**
     * Whole tree in depth-first order with direct/total question counts and questions still missing an answer key;
     * questions without a (live) partition are counted in the "not filed" bucket.
     */
    @Transactional(readOnly = true)
    public QuestionBankTreeResponse list(Long teacherId) {
        PartitionTree tree = tree(teacherId);
        Map<Long, Counts> direct = new HashMap<>();
        long[] unassigned = new long[2];
        jdbc.sql("""
                        select q.partition_id, count(*) as total,
                               count(*) filter (where not exists (select 1 from assessment.question_choices c
                                                                  where c.question_id = q.id and c.is_correct)) as missing
                        from assessment.questions q
                        where q.teacher_id = ? and q.deleted_at is null
                        group by q.partition_id
                        """).param(teacherId)
                .query(rs -> {
                    long partitionId = rs.getLong("partition_id");
                    boolean noPartition = rs.wasNull();
                    Counts counts = new Counts(rs.getLong("total"), rs.getLong("missing"));
                    if (noPartition || !tree.contains(partitionId)) {
                        unassigned[0] += counts.total();
                        unassigned[1] += counts.missing();
                    } else {
                        direct.put(partitionId, counts);
                    }
                });
        List<PartitionResponse> partitions = new ArrayList<>();
        long total = unassigned[0];
        long missing = unassigned[1];
        for (QuestionPartition p : tree.depthFirst()) {
            long subtreeTotal = 0;
            long subtreeMissing = 0;
            for (Long id : tree.selfAndDescendants(p.getId())) {
                Counts c = direct.getOrDefault(id, new Counts(0, 0));
                subtreeTotal += c.total();
                subtreeMissing += c.missing();
            }
            Counts own = direct.getOrDefault(p.getId(), new Counts(0, 0));
            total += own.total();
            missing += own.missing();
            partitions.add(new PartitionResponse(p.getId(), p.getName(), p.getParentId(), p.getSubjectId(),
                    tree.subjectName(p.getId()), p.getDisplayOrder(), tree.depth(p.getId()), tree.path(p.getId()),
                    own.total(), subtreeTotal, subtreeMissing));
        }
        return new QuestionBankTreeResponse(partitions, unassigned[0], unassigned[1], total, missing);
    }

    /**
     * Creates or updates (rename, change subject, move under another parent, reorder) a partition. The parent must be
     * the teacher's, not the partition itself or one of its descendants, the tree stays within {@value #MAX_DEPTH}
     * levels and sibling names stay unique.
     */
    @Transactional
    public PartitionResponse save(Long teacherId, Long partitionId, PartitionRequest request) {
        PartitionTree tree = tree(teacherId);
        QuestionPartition partition = partitionId == null ? new QuestionPartition() : requirePartition(teacherId, partitionId);
        Long parentId = request.parentId();
        if (parentId != null) {
            if (!tree.contains(parentId)) {
                throw ApiException.notFound("phân vùng cha");
            }
            if (partitionId != null && tree.isSelfOrDescendant(partitionId, parentId)) {
                throw ApiException.badRequest("Không thể chuyển phân vùng vào chính nó hoặc phân vùng con của nó");
            }
        }
        int depth = (parentId == null ? 0 : tree.depth(parentId)) + (partitionId == null ? 1 : tree.height(partitionId));
        if (depth > MAX_DEPTH) {
            throw ApiException.badRequest("Phân vùng chỉ lồng tối đa " + MAX_DEPTH + " cấp");
        }
        String name = request.name().trim();
        boolean duplicate = tree.childrenOf(parentId).stream()
                .anyMatch(s -> !s.getId().equals(partitionId) && s.getName().equalsIgnoreCase(name));
        if (duplicate) {
            throw ApiException.badRequest("Đã có phân vùng \"" + name + "\" ở cùng cấp");
        }
        boolean parentChanged = partitionId == null || !Objects.equals(partition.getParentId(), parentId);
        partition.setTeacherId(teacherId);
        partition.setName(name);
        partition.setSubjectId(requireSubject(teacherId, request.subjectId()));
        partition.setParentId(parentId);
        if (request.displayOrder() != null) {
            partition.setDisplayOrder(request.displayOrder());
        } else if (parentChanged) {
            partition.setDisplayOrder(tree.childrenOf(parentId).stream().filter(s -> !s.getId().equals(partitionId))
                    .mapToInt(QuestionPartition::getDisplayOrder).max().orElse(-1) + 1);
        }
        partitionRepository.saveAndFlush(partition);
        return list(teacherId).partitions().stream().filter(p -> p.id().equals(partition.getId())).findFirst().orElseThrow();
    }

    /**
     * Soft-deletes an empty-of-children partition; its questions move to {@code moveQuestionsTo} (null = not filed).
     * Refused while it still has sub-partitions.
     */
    @Transactional
    public void delete(Long teacherId, Long partitionId, Long moveQuestionsTo) {
        PartitionTree tree = tree(teacherId);
        QuestionPartition partition = requirePartition(teacherId, partitionId);
        if (!tree.childrenOf(partitionId).isEmpty()) {
            throw ApiException.badRequest("Hãy xoá hoặc chuyển các phân vùng con trước");
        }
        if (moveQuestionsTo != null && (moveQuestionsTo.equals(partitionId) || !tree.contains(moveQuestionsTo))) {
            throw ApiException.badRequest("Phân vùng nhận câu hỏi không hợp lệ");
        }
        questionRepository.movePartition(teacherId, partitionId, moveQuestionsTo);
        partition = requirePartition(teacherId, partitionId); // reloaded: the bulk update cleared the context
        partition.setDeletedAt(Instant.now());
    }

    /** Loads a partition owned by the teacher; 404 otherwise. */
    public QuestionPartition requirePartition(Long teacherId, Long partitionId) {
        return partitionRepository.findByIdAndTeacherIdAndDeletedAtIsNull(partitionId, teacherId)
                .orElseThrow(() -> ApiException.notFound("phân vùng"));
    }

    /** Validates that the subject belongs to the teacher; null subject is allowed. */
    private Long requireSubject(Long teacherId, Long subjectId) {
        if (subjectId == null) {
            return null;
        }
        return subjectRepository.findById(subjectId)
                .filter(s -> s.getTeacherId().equals(teacherId) && s.getDeletedAt() == null)
                .map(Subject::getId)
                .orElseThrow(() -> ApiException.notFound("môn học"));
    }
}
