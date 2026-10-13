package org.example.be.service.grading;

import lombok.RequiredArgsConstructor;
import org.example.be.entity.classroom.ClassEnrollment;
import org.example.be.entity.classroom.Classroom;
import org.example.be.repository.classroom.ClassEnrollmentRepository;
import org.example.be.repository.classroom.ClassroomRepository;
import org.example.be.service.classroom.ClassroomAccess;
import org.example.be.service.audit.AuditLogService;
import org.example.be.util.ExcelKit;
import org.example.be.exception.ApiException;
import org.example.be.dto.grading.GradingDtos.ComponentRequest;
import org.example.be.dto.grading.GradingDtos.ComponentResponse;
import org.example.be.dto.grading.GradingDtos.GradebookResponse;
import org.example.be.dto.grading.GradingDtos.GradeSettingsRequest;
import org.example.be.dto.grading.GradingDtos.GradebookRow;
import org.example.be.dto.grading.GradingDtos.ItemRequest;
import org.example.be.dto.grading.GradingDtos.ItemResponse;
import org.example.be.dto.grading.GradingDtos.SaveScoresRequest;
import org.example.be.dto.grading.GradingDtos.ScoreItem;
import org.example.be.dto.grading.GradingDtos.GradeStructure;
import org.example.be.dto.grading.GradingDtos.StructureComponent;
import org.example.be.dto.grading.GradingDtos.StudentComponentView;
import org.example.be.dto.grading.GradingDtos.StudentGradesResponse;
import org.example.be.dto.grading.GradingDtos.StudentItemView;
import org.example.be.entity.grading.ClassGradeSettings;
import org.example.be.entity.grading.GradeComponent;
import org.example.be.entity.grading.GradeItem;
import org.example.be.entity.grading.GradeItemScore;
import org.example.be.repository.grading.ClassGradeSettingsRepository;
import org.example.be.repository.grading.GradeComponentRepository;
import org.example.be.repository.grading.GradeItemRepository;
import org.example.be.repository.grading.GradeItemScoreRepository;
import org.example.be.service.notification.NotificationService;
import org.example.be.entity.user.Student;
import org.example.be.entity.user.TeacherProfile;
import org.example.be.repository.user.StudentRepository;
import org.example.be.repository.user.TeacherProfileRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Grade book rules: 10-point scale; component score = average of its items (optionally without the lowest one), or
 * 10 × (present + late) / sessions marked for an ATTENDANCE component (excused absences not counted); final score =
 * sum(component * weight) / 100 rounded to the class setting (default 2 decimals), only when weights total 100% and
 * every item is scored. Students always see component names/weights, but scores only for published components.
 */
@Service
@RequiredArgsConstructor
public class GradebookService {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final GradeComponentRepository componentRepository;
    private final GradeItemRepository itemRepository;
    private final GradeItemScoreRepository scoreRepository;
    private final ClassGradeSettingsRepository settingsRepository;
    private final ClassEnrollmentRepository enrollmentRepository;
    private final ClassroomRepository classroomRepository;
    private final StudentRepository studentRepository;
    private final TeacherProfileRepository teacherProfileRepository;
    private final ClassroomAccess access;
    private final NotificationService notificationService;
    private final AuditLogService auditLogService;
    private final JdbcClient jdbc;

    /** Gradebook of a class: current students with raw scores, per-component averages (2 decimals) and final grade. */
    @Transactional(readOnly = true)
    public GradebookResponse gradebook(Long teacherId, Long classId) {
        Classroom classroom = access.requireClass(teacherId, classId);
        List<GradeComponent> components = componentRepository.findByClassIdAndDeletedAtIsNullOrderByDisplayOrderAscIdAsc(classId);
        Map<Long, List<GradeItem>> items = itemsByComponent(components);
        List<ClassEnrollment> enrollments = enrollmentRepository.findCurrentByClassId(classId);
        Map<Long, Student> students = studentRepository.findAllById(enrollments.stream().map(ClassEnrollment::getStudentId).toList())
                .stream().collect(Collectors.toMap(Student::getId, Function.identity()));
        Map<Long, Map<Long, BigDecimal>> scores = scoresByEnrollment(items);
        Map<Long, Map<Long, String>> notes = notesByEnrollment(items);
        Map<Long, long[]> attendance = attendanceByEnrollment(classId);
        ClassGradeSettings settings = settings(classId);

        List<GradebookRow> rows = enrollments.stream().map(e -> {
            Map<Long, BigDecimal> studentScores = scores.getOrDefault(e.getId(), Map.of());
            long[] studentAttendance = attendance.get(e.getId());
            Map<Long, BigDecimal> averages = new LinkedHashMap<>();
            for (GradeComponent c : components) {
                BigDecimal average = componentAverage(c, items.getOrDefault(c.getId(), List.of()), studentScores, studentAttendance);
                if (average != null) {
                    averages.put(c.getId(), average.setScale(2, RoundingMode.HALF_UP));
                }
            }
            Student s = students.get(e.getStudentId());
            BigDecimal finalScore = finalScore(components, items, studentScores, studentAttendance, settings.getDecimalPlaces());
            return new GradebookRow(e.getId(), e.getStudentId(), s.getDisplayName(), s.hasAccount(), studentScores,
                    averages, finalScore, passed(finalScore, settings), notes.getOrDefault(e.getId(), Map.of()));
        }).sorted(Comparator.comparing(GradebookRow::displayName, String.CASE_INSENSITIVE_ORDER)).toList();

        return new GradebookResponse(classId, classroom.getClassName(), totalWeight(components),
                settings.isFinalGradePublished(),
                components.stream().map(c -> toComponent(c, items.getOrDefault(c.getId(), List.of()))).toList(), rows,
                settings.getDecimalPlaces(), settings.getPassingScore());
    }

    /** Saves the rounding (0–2 decimals) and passing score of the class's final grade. */
    @Transactional
    public GradebookResponse updateSettings(Long teacherId, Long classId, GradeSettingsRequest request) {
        access.requireClass(teacherId, classId);
        ClassGradeSettings settings = settings(classId);
        settings.setDecimalPlaces((short) request.decimalPlaces());
        settings.setPassingScore(request.passingScore() == null ? null : request.passingScore().setScale(2, RoundingMode.HALF_UP));
        settingsRepository.save(settings);
        return gradebook(teacherId, classId);
    }

    /**
     * Copies the grade book structure of another class of the teacher: components (name, weight, description, order,
     * source, drop-lowest) with their column names, plus rounding and passing score. Scores and publication are not
     * copied. Grading periods are not copied (copied components start with NONE). The target class must have no
     * components yet.
     */
    @Transactional
    public GradebookResponse copyStructure(Long teacherId, Long classId, Long sourceClassId) {
        access.requireClass(teacherId, sourceClassId);
        if (classId.equals(sourceClassId)) {
            throw ApiException.badRequest("Chọn một lớp khác để sao chép");
        }
        GradeStructure structure = structureOf(teacherId, sourceClassId);
        if (structure.components().isEmpty()) {
            throw ApiException.badRequest("Lớp nguồn chưa có đầu điểm");
        }
        return applyStructure(teacherId, classId, structure);
    }

    /** Structure (components, column names, rounding, passing score) of the teacher's class; 404 for another class. */
    @Transactional(readOnly = true)
    public GradeStructure structureOf(Long teacherId, Long classId) {
        access.requireClass(teacherId, classId);
        List<GradeComponent> components = componentRepository.findByClassIdAndDeletedAtIsNullOrderByDisplayOrderAscIdAsc(classId);
        Map<Long, List<GradeItem>> items = itemsByComponent(components);
        ClassGradeSettings settings = settings(classId);
        return new GradeStructure(settings.getDecimalPlaces(), settings.getPassingScore(), components.stream()
                .map(c -> new StructureComponent(c.getComponentName(), c.getWeightPercent(), c.getDescription(),
                        c.getDisplayOrder(), c.getSourceType(), c.isDropLowest(),
                        items.getOrDefault(c.getId(), List.of()).stream().map(GradeItem::getItemName).toList()))
                .toList());
    }

    /**
     * Creates the components and columns of a structure in the teacher's class (unpublished, no scores) and copies the
     * rounding and passing score. Grading periods are not copied (new components start with NONE). The class must have
     * no components yet; total weight above 100% is refused.
     */
    @Transactional
    public GradebookResponse applyStructure(Long teacherId, Long classId, GradeStructure structure) {
        access.requireClass(teacherId, classId);
        if (!componentRepository.findByClassIdAndDeletedAtIsNullOrderByDisplayOrderAscIdAsc(classId).isEmpty()) {
            throw ApiException.badRequest("Lớp đã có đầu điểm, hãy xoá các đầu điểm hiện có trước khi sao chép");
        }
        BigDecimal total = structure.components().stream().map(StructureComponent::weightPercent)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.compareTo(HUNDRED) > 0) {
            throw ApiException.badRequest("Tổng trọng số của mẫu vượt 100%");
        }
        for (StructureComponent source : structure.components()) {
            GradeComponent copy = new GradeComponent();
            copy.setTeacherId(teacherId);
            copy.setClassId(classId);
            copy.setComponentName(source.componentName());
            copy.setWeightPercent(source.weightPercent());
            copy.setDescription(source.description());
            copy.setDisplayOrder(source.displayOrder());
            copy.setSourceType(source.sourceType() == null ? GradeComponent.SourceType.MANUAL : source.sourceType());
            copy.setDropLowest(source.dropLowest());
            componentRepository.save(copy);
            List<String> names = source.items() == null || source.items().isEmpty() ? List.of(source.componentName()) : source.items();
            for (int i = 0; i < names.size(); i++) {
                GradeItem item = new GradeItem();
                item.setClassId(classId);
                item.setComponentId(copy.getId());
                item.setItemName(names.get(i));
                item.setDisplayOrder(i);
                itemRepository.save(item);
            }
        }
        ClassGradeSettings settings = settings(classId);
        settings.setDecimalPlaces((short) Math.max(0, Math.min(2, structure.decimalPlaces())));
        settings.setPassingScore(structure.passingScore());
        settingsRepository.save(settings);
        itemRepository.flush();
        return gradebook(teacherId, classId);
    }

    /** Excel of the class grade book: each student's component averages, final grade and pass/fail. */
    @Transactional(readOnly = true)
    public byte[] exportExcel(Long teacherId, Long classId) {
        GradebookResponse book = gradebook(teacherId, classId);
        List<ExcelKit.Column<GradebookRow>> columns = new ArrayList<>();
        columns.add(new ExcelKit.Column<>("Học viên", 28, GradebookRow::displayName));
        for (ComponentResponse c : book.components()) {
            columns.add(new ExcelKit.Column<>(c.componentName() + " (" + c.weightPercent().stripTrailingZeros().toPlainString() + "%)",
                    16, row -> row.componentAverages().get(c.id())));
        }
        columns.add(new ExcelKit.Column<>("Điểm tổng kết", 14, GradebookRow::finalScore));
        if (book.passingScore() != null) {
            columns.add(new ExcelKit.Column<>("Kết quả", 12,
                    row -> row.passed() == null ? null : row.passed() ? "Đạt" : "Chưa đạt"));
        }
        return ExcelKit.table("Bảng điểm", columns, book.rows());
    }

    /**
     * Adds a component with one default score column and its grading period (null type = NONE); rejected when total
     * weight would exceed 100% or the period is invalid (400).
     */
    @Transactional
    public ComponentResponse createComponent(Long teacherId, Long classId, ComponentRequest request) {
        access.requireClass(teacherId, classId);
        List<GradeComponent> existing = componentRepository.findByClassIdAndDeletedAtIsNullOrderByDisplayOrderAscIdAsc(classId);
        if (totalWeight(existing).add(request.weightPercent()).compareTo(HUNDRED) > 0) {
            throw ApiException.badRequest("Tổng trọng số các đầu điểm vượt quá 100%");
        }
        GradeComponent component = new GradeComponent();
        component.setTeacherId(teacherId);
        component.setClassId(classId);
        component.setDisplayOrder(request.displayOrder() != null ? request.displayOrder() : existing.size());
        applyComponent(component, request);
        applyPeriod(component, request.periodType(), request.periodStart(), request.periodEnd());
        component.setSourceType(request.sourceType() != null ? request.sourceType() : GradeComponent.SourceType.MANUAL);
        if (component.getSourceType() == GradeComponent.SourceType.ATTENDANCE && existing.stream()
                .anyMatch(c -> c.getSourceType() == GradeComponent.SourceType.ATTENDANCE)) {
            throw ApiException.badRequest("Lớp đã có đầu điểm chuyên cần");
        }
        componentRepository.save(component);
        hideFinalIfPublished(teacherId, classId); // a new component starts unpublished
        if (component.getSourceType() == GradeComponent.SourceType.ATTENDANCE) {
            return toComponent(component, List.of()); // scored from attendance, no columns
        }
        // A new component starts with one score column; the teacher can add more.
        GradeItem first = new GradeItem();
        first.setClassId(classId);
        first.setComponentId(component.getId());
        first.setItemName(request.componentName() + " 1");
        itemRepository.save(first);
        return toComponent(component, List.of(first));
    }

    /**
     * Updates name, weight, description, order and grading period of a component; total weight must stay ≤ 100%.
     * A null {@code periodType} keeps the current period (older clients), NONE clears it. 404 if not owned.
     */
    @Transactional
    public ComponentResponse updateComponent(Long teacherId, Long componentId, ComponentRequest request) {
        GradeComponent component = requireComponent(teacherId, componentId);
        BigDecimal othersWeight = totalWeight(componentRepository.findByClassIdAndDeletedAtIsNullOrderByDisplayOrderAscIdAsc(component.getClassId())
                .stream().filter(c -> !c.getId().equals(componentId)).toList());
        if (othersWeight.add(request.weightPercent()).compareTo(HUNDRED) > 0) {
            throw ApiException.badRequest("Tổng trọng số các đầu điểm vượt quá 100%");
        }
        applyComponent(component, request);
        if (request.periodType() != null) {
            applyPeriod(component, request.periodType(), request.periodStart(), request.periodEnd());
        }
        if (request.displayOrder() != null) {
            component.setDisplayOrder(request.displayOrder());
        }
        return toComponent(component, itemRepository.findByComponentIdAndDeletedAtIsNull(componentId));
    }

    /** Soft-deletes a component together with its score columns. */
    @Transactional
    public void deleteComponent(Long teacherId, Long componentId) {
        GradeComponent component = requireComponent(teacherId, componentId);
        Instant now = Instant.now();
        component.setDeletedAt(now);
        itemRepository.findByComponentIdAndDeletedAtIsNull(componentId).forEach(i -> i.setDeletedAt(now));
    }

    /**
     * Publishing is per component for the whole class; only the in-app notification is sent (no email).
     * Hiding a component also hides the class final grade if it was published.
     */
    @Transactional
    public ComponentResponse setPublished(Long teacherId, Long componentId, boolean published) {
        GradeComponent component = requireComponent(teacherId, componentId);
        boolean newlyPublished = published && !component.isPublished();
        component.setPublished(published);
        component.setPublishedAt(published ? Instant.now() : null);
        if (!published) {
            hideFinalIfPublished(teacherId, component.getClassId());
        }
        if (newlyPublished) {
            String className = classroomRepository.findById(component.getClassId()).map(Classroom::getClassName).orElse("");
            notifyClass(component.getClassId(), "GRADE_COMPONENT_PUBLISHED",
                    "Đã có điểm " + component.getComponentName() + " – " + className);
        }
        return toComponent(component, itemRepository.findByComponentIdAndDeletedAtIsNull(componentId));
    }

    /**
     * Publishes or hides the final grade; students are notified the first time it is published. Publishing is rejected
     * (400) while any component of the class is still hidden, so a hidden score cannot be derived from the final grade.
     */
    @Transactional
    public void setFinalPublished(Long teacherId, Long classId, boolean published) {
        Classroom classroom = access.requireClass(teacherId, classId);
        if (published) {
            List<String> hidden = componentRepository.findByClassIdAndDeletedAtIsNullOrderByDisplayOrderAscIdAsc(classId).stream()
                    .filter(c -> !c.isPublished()).map(GradeComponent::getComponentName).toList();
            if (!hidden.isEmpty()) {
                throw ApiException.badRequest("Công bố tất cả đầu điểm trước khi công bố điểm tổng (còn: " + String.join(", ", hidden) + ")");
            }
        }
        ClassGradeSettings settings = settingsRepository.findById(classId).orElseGet(() -> {
            ClassGradeSettings s = new ClassGradeSettings();
            s.setClassId(classId);
            return s;
        });
        boolean newlyPublished = published && !settings.isFinalGradePublished();
        settings.setFinalGradePublished(published);
        settings.setFinalGradePublishedAt(published ? Instant.now() : null);
        settingsRepository.save(settings);
        if (newlyPublished) {
            notifyClass(classId, "FINAL_GRADE_PUBLISHED", "Đã có điểm tổng kết lớp " + classroom.getClassName());
        }
    }

    /** Adds a score column at the end of the component. */
    @Transactional
    public ItemResponse addItem(Long teacherId, Long componentId, ItemRequest request) {
        GradeComponent component = requireComponent(teacherId, componentId);
        if (component.getSourceType() == GradeComponent.SourceType.ATTENDANCE) {
            throw ApiException.badRequest("Đầu điểm chuyên cần được tính tự động từ điểm danh");
        }
        GradeItem item = new GradeItem();
        item.setClassId(component.getClassId());
        item.setComponentId(componentId);
        item.setItemName(request.itemName().trim());
        item.setAssessedOn(request.assessedOn());
        item.setDisplayOrder(itemRepository.findByComponentIdAndDeletedAtIsNull(componentId).size());
        itemRepository.save(item);
        return new ItemResponse(item.getId(), item.getItemName(), item.getAssessedOn());
    }

    /** Soft-deletes a score column owned by the teacher. */
    @Transactional
    public void deleteItem(Long teacherId, Long itemId) {
        GradeItem item = itemRepository.findById(itemId).filter(i -> i.getDeletedAt() == null)
                .orElseThrow(() -> ApiException.notFound("cột điểm"));
        requireComponent(teacherId, item.getComponentId());
        item.setDeletedAt(Instant.now());
    }

    /** Upserts scores; changing an existing score is audited but never notified to students. */
    @Transactional
    public GradebookResponse saveScores(Long teacherId, Long classId, SaveScoresRequest request) {
        access.requireClass(teacherId, classId);
        Map<Long, GradeItem> items = new HashMap<>();
        for (ScoreItem entry : request.scores()) {
            GradeItem item = items.computeIfAbsent(entry.gradeItemId(), id -> itemRepository.findById(id)
                    .filter(i -> i.getDeletedAt() == null && i.getClassId().equals(classId))
                    .orElseThrow(() -> ApiException.notFound("cột điểm")));
            ClassEnrollment enrollment = access.requireEnrollment(teacherId, entry.enrollmentId());
            if (!enrollment.getClassId().equals(item.getClassId())) {
                throw ApiException.badRequest("Học viên không thuộc lớp này");
            }
            GradeItemScore score = scoreRepository.findByGradeItemIdAndEnrollmentId(item.getId(), enrollment.getId()).orElse(null);
            if (entry.score() == null) {
                if (score != null) {
                    audit(teacherId, score, score.getScore(), null);
                    scoreRepository.delete(score);
                }
                continue;
            }
            BigDecimal value = entry.score().setScale(2, RoundingMode.HALF_UP);
            if (score == null) {
                score = new GradeItemScore();
                score.setClassId(classId);
                score.setGradeItemId(item.getId());
                score.setEnrollmentId(enrollment.getId());
            } else if (score.getScore().compareTo(value) != 0) {
                audit(teacherId, score, score.getScore(), value);
            }
            if (entry.note() != null) {
                score.setTeacherComment(entry.note().isBlank() ? null : entry.note().trim());
            }
            score.setScore(value);
            score.setGradedByUserId(teacherId);
            score.setGradedAt(Instant.now());
            scoreRepository.save(score);
        }
        scoreRepository.flush();
        return gradebook(teacherId, classId);
    }

    /** Grades of one student across all their classes/teachers, filtered by publication. */
    @Transactional(readOnly = true)
    public List<StudentGradesResponse> forStudent(Long studentId) {
        List<ClassEnrollment> enrollments = enrollmentRepository.findByStudentIdAndDeletedAtIsNull(studentId);
        List<StudentGradesResponse> result = new ArrayList<>();
        if (enrollments.isEmpty()) {
            return result;
        }
        List<Long> classIds = enrollments.stream().map(ClassEnrollment::getClassId).distinct().toList();
        Map<Long, Classroom> classrooms = classroomRepository.findAllById(classIds).stream()
                .collect(Collectors.toMap(Classroom::getId, c -> c));
        Map<Long, List<GradeComponent>> componentsByClass = componentRepository
                .findByClassIdInAndDeletedAtIsNullOrderByDisplayOrderAscIdAsc(classIds).stream()
                .collect(Collectors.groupingBy(GradeComponent::getClassId));
        Map<Long, String> teacherNames = new HashMap<>();
        for (ClassEnrollment e : enrollments) {
            Classroom classroom = classrooms.get(e.getClassId());
            List<GradeComponent> components = componentsByClass.getOrDefault(e.getClassId(), List.of());
            if (components.isEmpty()) {
                continue;
            }
            Map<Long, List<GradeItem>> items = itemsByComponent(components);
            Map<Long, BigDecimal> myScores = scoresByEnrollment(items).getOrDefault(e.getId(), Map.of());
            Map<Long, String> myNotes = notesByEnrollment(items).getOrDefault(e.getId(), Map.of());
            long[] myAttendance = attendanceByEnrollment(classroom.getId()).get(e.getId());
            List<StudentComponentView> views = components.stream().map(c -> {
                List<GradeItem> componentItems = items.getOrDefault(c.getId(), List.of());
                if (!c.isPublished()) {
                    return new StudentComponentView(c.getComponentName(), c.getWeightPercent(), false, null, List.of(),
                            c.getSourceType());
                }
                BigDecimal avg = componentAverage(c, componentItems, myScores, myAttendance);
                return new StudentComponentView(c.getComponentName(), c.getWeightPercent(), true,
                        avg == null ? null : avg.setScale(2, RoundingMode.HALF_UP),
                        componentItems.stream().map(i -> new StudentItemView(i.getItemName(), myScores.get(i.getId()),
                                myNotes.get(i.getId()))).toList(),
                        c.getSourceType());
            }).toList();
            ClassGradeSettings settings = settings(classroom.getId());
            // The final grade is visible only when published AND every component is published (nothing hidden can be derived)
            boolean finalPublished = settings.isFinalGradePublished() && components.stream().allMatch(GradeComponent::isPublished);
            String teacherName = teacherNames.computeIfAbsent(classroom.getTeacherId(),
                    id -> teacherProfileRepository.findById(id).map(TeacherProfile::getFullName).orElse(null));
            BigDecimal finalScore = finalPublished
                    ? finalScore(components, items, myScores, myAttendance, settings.getDecimalPlaces()) : null;
            result.add(new StudentGradesResponse(classroom.getId(), classroom.getClassName(), teacherName, views, finalPublished,
                    finalScore, settings.getPassingScore(), passed(finalScore, settings)));
        }
        return result;
    }

    // ----- calculation -----

    /**
     * Component score of one student (6 decimals): for ATTENDANCE, 10 × attended / marked sessions ({@code attendance}
     * = [marked without excused absences, present + late]); otherwise the average of the scored columns, without the
     * lowest score when the component drops it and 2+ scores exist. Null when there is nothing to average.
     */
    static BigDecimal componentAverage(GradeComponent component, List<GradeItem> items, Map<Long, BigDecimal> scores,
                                       long[] attendance) {
        if (component.getSourceType() == GradeComponent.SourceType.ATTENDANCE) {
            if (attendance == null || attendance[0] == 0) {
                return null;
            }
            return BigDecimal.valueOf(attendance[1]).multiply(BigDecimal.TEN)
                    .divide(BigDecimal.valueOf(attendance[0]), 6, RoundingMode.HALF_UP);
        }
        List<BigDecimal> values = items.stream().map(i -> scores.get(i.getId())).filter(Objects::nonNull).toList();
        if (values.isEmpty()) {
            return null;
        }
        BigDecimal sum = values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (component.isDropLowest() && values.size() >= 2) {
            BigDecimal lowest = values.stream().min(Comparator.naturalOrder()).orElseThrow();
            return sum.subtract(lowest).divide(BigDecimal.valueOf(values.size() - 1L), 6, RoundingMode.HALF_UP);
        }
        return sum.divide(BigDecimal.valueOf(values.size()), 6, RoundingMode.HALF_UP);
    }

    /**
     * Weighted final grade rounded to {@code decimals}; null unless weights total exactly 100% and every component is
     * complete (all columns scored, or at least one marked session for an attendance component).
     */
    static BigDecimal finalScore(List<GradeComponent> components, Map<Long, List<GradeItem>> items, Map<Long, BigDecimal> scores,
                                 long[] attendance, int decimals) {
        if (components.isEmpty() || totalWeight(components).compareTo(HUNDRED) != 0) {
            return null;
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (GradeComponent c : components) {
            List<GradeItem> componentItems = items.getOrDefault(c.getId(), List.of());
            boolean complete = c.getSourceType() == GradeComponent.SourceType.ATTENDANCE
                    ? attendance != null && attendance[0] > 0
                    : !componentItems.isEmpty() && componentItems.stream().allMatch(i -> scores.containsKey(i.getId()));
            if (!complete) {
                return null;
            }
            sum = sum.add(componentAverage(c, componentItems, scores, attendance).multiply(c.getWeightPercent()));
        }
        return sum.divide(HUNDRED, decimals, RoundingMode.HALF_UP);
    }

    /** Whether the final score reaches the passing score; null when either is missing. */
    private static Boolean passed(BigDecimal finalScore, ClassGradeSettings settings) {
        return finalScore == null || settings.getPassingScore() == null ? null
                : finalScore.compareTo(settings.getPassingScore()) >= 0;
    }

    /** Grade settings of the class, or unsaved defaults (2 decimals, no passing score). */
    private ClassGradeSettings settings(Long classId) {
        return settingsRepository.findById(classId).orElseGet(() -> {
            ClassGradeSettings s = new ClassGradeSettings();
            s.setClassId(classId);
            return s;
        });
    }

    /**
     * enrollmentId → [sessions marked without excused absences, present + late] for the class (cancelled sessions
     * excluded), used by attendance components.
     */
    private Map<Long, long[]> attendanceByEnrollment(Long classId) {
        Map<Long, long[]> result = new HashMap<>();
        jdbc.sql("""
                        select a.enrollment_id,
                               count(*) filter (where a.attendance_status <> 'ABSENT_EXCUSED') as marked,
                               count(*) filter (where a.attendance_status in ('PRESENT', 'LATE')) as attended
                        from classroom.session_attendances a
                        join classroom.class_sessions cs on cs.id = a.session_id
                        where a.class_id = ? and cs.session_status <> 'CANCELLED' and cs.deleted_at is null
                        group by a.enrollment_id
                        """).param(classId)
                .query(rs -> {
                    result.put(rs.getLong("enrollment_id"), new long[]{rs.getLong("marked"), rs.getLong("attended")});
                });
        return result;
    }

    /** Sum of component weights. */
    private static BigDecimal totalWeight(List<GradeComponent> components) {
        return components.stream().map(GradeComponent::getWeightPercent).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    // ----- helpers -----

    /** Active columns grouped by component, in display order. */
    private Map<Long, List<GradeItem>> itemsByComponent(List<GradeComponent> components) {
        if (components.isEmpty()) {
            return Map.of();
        }
        return itemRepository.findByComponentIdInAndDeletedAtIsNullOrderByDisplayOrderAscIdAsc(
                components.stream().map(GradeComponent::getId).toList()).stream()
                .collect(Collectors.groupingBy(GradeItem::getComponentId, LinkedHashMap::new, Collectors.toList()));
    }

    /** enrollmentId -> (gradeItemId -> score). */
    private Map<Long, Map<Long, BigDecimal>> scoresByEnrollment(Map<Long, List<GradeItem>> items) {
        List<Long> itemIds = items.values().stream().flatMap(List::stream).map(GradeItem::getId).toList();
        if (itemIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Map<Long, BigDecimal>> result = new HashMap<>();
        for (GradeItemScore s : scoreRepository.findByGradeItemIdIn(itemIds)) {
            result.computeIfAbsent(s.getEnrollmentId(), k -> new HashMap<>()).put(s.getGradeItemId(), s.getScore());
        }
        return result;
    }

    /** enrollmentId -> (gradeItemId -> teacher's note), only scores that have a note. */
    private Map<Long, Map<Long, String>> notesByEnrollment(Map<Long, List<GradeItem>> items) {
        List<Long> itemIds = items.values().stream().flatMap(List::stream).map(GradeItem::getId).toList();
        Map<Long, Map<Long, String>> result = new HashMap<>();
        if (!itemIds.isEmpty()) {
            for (GradeItemScore s : scoreRepository.findByGradeItemIdIn(itemIds)) {
                if (s.getTeacherComment() != null) {
                    result.computeIfAbsent(s.getEnrollmentId(), k -> new HashMap<>()).put(s.getGradeItemId(), s.getTeacherComment());
                }
            }
        }
        return result;
    }

    /** Sends an in-app notification to every current student of the class, linking to /learn/grades. */
    private void notifyClass(Long classId, String type, String title) {
        List<Long> studentIds = enrollmentRepository.findCurrentByClassId(classId).stream().map(ClassEnrollment::getStudentId).toList();
        studentRepository.findAllById(studentIds).forEach(s -> notificationService.notify(s.getUserId(), type, title, null, "/learn/grades"));
    }

    /** Hides the class final grade when it is currently published (no notification) and records an audit entry. */
    private void hideFinalIfPublished(Long teacherId, Long classId) {
        settingsRepository.findById(classId).filter(ClassGradeSettings::isFinalGradePublished).ifPresent(settings -> {
            settings.setFinalGradePublished(false);
            settings.setFinalGradePublishedAt(null);
            settingsRepository.save(settings);
            auditLogService.record(teacherId, teacherId, "FINAL_GRADE_AUTO_HIDDEN", "class_grade_settings", classId,
                    Map.of("finalGradePublished", true), Map.of("finalGradePublished", false));
        });
    }

    /** Audits a score change. */
    private void audit(Long teacherId, GradeItemScore score, BigDecimal oldValue, BigDecimal newValue) {
        Map<String, Object> oldValues = new HashMap<>();
        oldValues.put("score", oldValue);
        Map<String, Object> newValues = new HashMap<>();
        newValues.put("score", newValue);
        auditLogService.record(teacherId, teacherId, "GRADE_SCORE_UPDATED", "grade_item_scores", score.getId(), oldValues, newValues);
    }

    /** Loads a component owned by the teacher; 404 otherwise. */
    private GradeComponent requireComponent(Long teacherId, Long componentId) {
        return componentRepository.findByIdAndTeacherIdAndDeletedAtIsNull(componentId, teacherId)
                .orElseThrow(() -> ApiException.notFound("đầu điểm"));
    }

    /** Copies name, weight (2 decimals) and description from the request. */
    private static void applyComponent(GradeComponent component, ComponentRequest request) {
        component.setComponentName(request.componentName().trim());
        component.setWeightPercent(request.weightPercent().setScale(2, RoundingMode.HALF_UP));
        component.setDescription(request.description());
        if (request.dropLowest() != null) {
            component.setDropLowest(request.dropLowest());
        }
    }

    /** Maps a component and its columns to the DTO. */
    private static ComponentResponse toComponent(GradeComponent c, List<GradeItem> items) {
        return new ComponentResponse(c.getId(), c.getComponentName(), c.getWeightPercent(), c.getDescription(),
                c.getDisplayOrder(), c.isPublished(),
                items.stream().map(i -> new ItemResponse(i.getId(), i.getItemName(), i.getAssessedOn())).toList(),
                c.getSourceType(), c.isDropLowest(), c.getPeriodType(), c.getPeriodStart(), c.getPeriodEnd(),
                GradePeriods.label(c.getPeriodType(), c.getPeriodStart(), c.getPeriodEnd()));
    }

    /**
     * Normalizes the grading period (see {@link GradePeriods#normalize}) and stores it on the component; null type
     * clears the period (NONE).
     *
     * @throws ApiException 400 when a required date is missing or a course range is reversed
     */
    private static void applyPeriod(GradeComponent component, GradeComponent.PeriodType type, LocalDate start, LocalDate end) {
        GradePeriods.Period period = GradePeriods.normalize(type, start, end);
        component.setPeriodType(period.type());
        component.setPeriodStart(period.start());
        component.setPeriodEnd(period.end());
    }
}
