package org.example.be.service.user;

import lombok.RequiredArgsConstructor;
import org.example.be.auth.entity.StudentTemporaryPassword;
import org.example.be.auth.entity.User;
import org.example.be.auth.repository.RefreshTokenRepository;
import org.example.be.auth.repository.StudentTemporaryPasswordRepository;
import org.example.be.auth.repository.UserRepository;
import org.example.be.entity.classroom.ClassEnrollment;
import org.example.be.entity.classroom.ClassJoinRequest;
import org.example.be.entity.classroom.ClassStatus;
import org.example.be.entity.classroom.Classroom;
import org.example.be.entity.classroom.SessionAttendance;
import org.example.be.repository.classroom.ClassEnrollmentRepository;
import org.example.be.repository.classroom.ClassJoinRequestRepository;
import org.example.be.repository.classroom.ClassroomRepository;
import org.example.be.repository.classroom.SessionAttendanceRepository;
import org.example.be.service.classroom.ClassroomAccess;
import org.example.be.service.audit.AuditLogService;
import org.example.be.config.EduscribProperties;
import org.example.be.util.ExcelKit;
import org.example.be.exception.ApiException;
import org.example.be.util.SecureTokens;
import org.example.be.service.notification.NotificationService;
import org.example.be.service.subscription.PlanQuotaService;
import org.example.be.dto.user.StudentDtos.ClaimInviteResponse;
import org.example.be.dto.user.StudentDtos.CreateStudentRequest;
import org.example.be.dto.user.StudentDtos.EnrollRequest;
import org.example.be.dto.user.StudentDtos.JoinRequestResponse;
import org.example.be.dto.user.StudentDtos.ReviewJoinRequest;
import org.example.be.dto.user.StudentDtos.RosterEntryResponse;
import org.example.be.dto.user.StudentDtos.StudentClassInfo;
import org.example.be.dto.user.StudentDtos.StudentFilter;
import org.example.be.dto.user.StudentDtos.StudentMetrics;
import org.example.be.dto.user.StudentDtos.StudentResponse;
import org.example.be.dto.user.StudentDtos.StudentSummaryResponse;
import org.example.be.dto.user.StudentDtos.TemporaryPasswordResponse;
import org.example.be.dto.user.StudentDtos.UpdateStudentRequest;
import org.example.be.entity.user.Student;
import org.example.be.entity.user.StudentProfileClaimInvite;
import org.example.be.entity.user.TeacherStudent;
import org.example.be.entity.user.TeacherStudentStatus;
import org.example.be.repository.user.StudentProfileClaimInviteRepository;
import org.example.be.repository.user.StudentRepository;
import org.example.be.repository.user.TeacherStudentRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TeacherStudentService {

    private static final int TEMPORARY_PASSWORD_MINUTES = 30;
    private static final int CLAIM_INVITE_DAYS = 7;

    private final StudentRepository studentRepository;
    private final TeacherStudentRepository teacherStudentRepository;
    private final StudentProfileClaimInviteRepository claimInviteRepository;
    private final ClassEnrollmentRepository enrollmentRepository;
    private final ClassroomRepository classroomRepository;
    private final ClassJoinRequestRepository joinRequestRepository;
    private final SessionAttendanceRepository attendanceRepository;
    private final UserRepository userRepository;
    private final StudentTemporaryPasswordRepository temporaryPasswordRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final ClassroomAccess access;
    private final PlanQuotaService planQuotaService;
    private final NotificationService notificationService;
    private final AuditLogService auditLogService;
    private final PasswordEncoder passwordEncoder;
    private final EduscribProperties properties;
    private final JdbcClient jdbc;

    /** The teacher's non-deleted students sorted by name, each with login method, classes and metrics. */
    @Transactional(readOnly = true)
    public List<StudentResponse> listStudents(Long teacherId) {
        return listStudents(teacherId, StudentFilter.none());
    }

    /**
     * The teacher's students filtered by class (current enrollment), academic group (GOOD: average ≥ 8;
     * NEEDS_SUPPORT: average < 6.5 or more than 2 absences in 30 days; ABSENT: more than 2 absences in 30 days),
     * tuition (UNPAID, OVERDUE, PAID) and a keyword in name, code or guardian contact.
     */
    @Transactional(readOnly = true)
    public List<StudentResponse> listStudents(Long teacherId, StudentFilter filter) {
        List<TeacherStudent> relations = teacherStudentRepository.findByTeacherIdOrderByCreatedAtDesc(teacherId);
        Map<Long, Student> students = studentRepository.findAllById(relations.stream().map(TeacherStudent::getStudentId).toList())
                .stream().collect(Collectors.toMap(Student::getId, Function.identity()));
        Map<Long, String> classNames = classroomRepository.findByTeacherIdAndDeletedAtIsNullOrderByCreatedAtDesc(teacherId)
                .stream().collect(Collectors.toMap(Classroom::getId, Classroom::getClassName));
        Map<Long, StudentMetrics> metrics = metrics(teacherId);
        // Login methods and enrollments for the whole list in two queries (not per student)
        Map<Long, String> loginMethods = loginMethods(students.values());
        Map<Long, List<ClassEnrollment>> enrollments = enrollmentRepository.findByTeacherIdAndDeletedAtIsNull(teacherId).stream()
                .collect(Collectors.groupingBy(ClassEnrollment::getStudentId));
        return relations.stream()
                .filter(r -> students.containsKey(r.getStudentId()) && students.get(r.getStudentId()).getDeletedAt() == null)
                .map(r -> toResponse(teacherId, r, students.get(r.getStudentId()), classNames,
                        metrics.getOrDefault(r.getStudentId(), StudentMetrics.empty()),
                        loginMethods.getOrDefault(r.getStudentId(), "NONE"), enrollments.getOrDefault(r.getStudentId(), List.of())))
                .filter(s -> matches(s, filter))
                .sorted(Comparator.comparing(StudentResponse::displayName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** One student linked to the teacher; 404 otherwise. */
    @Transactional(readOnly = true)
    public StudentResponse getStudent(Long teacherId, Long studentId) {
        TeacherStudent relation = requireRelation(teacherId, studentId);
        Map<Long, String> classNames = classroomRepository.findByTeacherIdAndDeletedAtIsNullOrderByCreatedAtDesc(teacherId)
                .stream().collect(Collectors.toMap(Classroom::getId, Classroom::getClassName));
        Student student = studentRepository.findById(studentId).orElseThrow();
        return toResponse(teacherId, relation, student, classNames, metrics(teacherId).getOrDefault(studentId, StudentMetrics.empty()),
                loginMethods(List.of(student)).getOrDefault(studentId, "NONE"),
                enrollmentRepository.findByTeacherIdAndStudentIdAndDeletedAtIsNull(teacherId, studentId));
    }

    /** Numbers for the top of the student screen, computed over the teacher's active students. */
    @Transactional(readOnly = true)
    public StudentSummaryResponse summary(Long teacherId) {
        List<StudentResponse> active = listStudents(teacherId).stream()
                .filter(s -> s.relationshipStatus() == TeacherStudentStatus.ACTIVE).toList();
        Instant monthStart = LocalDate.now(properties.zoneId()).withDayOfMonth(1).atStartOfDay(properties.zoneId()).toInstant();
        return new StudentSummaryResponse(active.size(),
                active.stream().filter(s -> !s.startedAt().isBefore(monthStart)).count(),
                active.stream().filter(s -> matches(s, new StudentFilter(null, "GOOD", null, null))).count(),
                active.stream().filter(s -> matches(s, new StudentFilter(null, "NEEDS_SUPPORT", null, null))).count(),
                active.stream().filter(s -> s.metrics().unpaidAmount() > 0).count(),
                active.stream().filter(s -> s.metrics().overdueAmount() > 0).count(),
                active.stream().mapToLong(s -> s.metrics().unpaidAmount()).sum());
    }

    /** Excel list of the (filtered) students with code, classes, guardian contact, average, attendance and debt. */
    @Transactional(readOnly = true)
    public byte[] exportExcel(Long teacherId, StudentFilter filter) {
        return ExcelKit.table("Học viên", List.of(
                new ExcelKit.Column<StudentResponse>("Mã HV", 12, StudentResponse::studentCode),
                new ExcelKit.Column<StudentResponse>("Họ tên", 28, StudentResponse::displayName),
                new ExcelKit.Column<StudentResponse>("Ngày sinh", 12, StudentResponse::dateOfBirth),
                new ExcelKit.Column<StudentResponse>("Lớp đang học", 32, s -> s.classes().stream()
                        .filter(c -> c.enrollmentStatus() != ClassEnrollment.Status.WITHDRAWN)
                        .map(StudentClassInfo::className).collect(Collectors.joining(", "))),
                new ExcelKit.Column<StudentResponse>("Phụ huynh", 22, StudentResponse::guardianName),
                new ExcelKit.Column<StudentResponse>("SĐT phụ huynh", 16, StudentResponse::guardianPhone),
                new ExcelKit.Column<StudentResponse>("Email phụ huynh", 26, StudentResponse::guardianEmail),
                new ExcelKit.Column<StudentResponse>("Điểm TB", 10, s -> s.metrics().averageScore()),
                new ExcelKit.Column<StudentResponse>("Chuyên cần (%)", 14, s -> s.metrics().attendanceRate()),
                new ExcelKit.Column<StudentResponse>("Còn nợ (đ)", 14, s -> s.metrics().unpaidAmount()),
                new ExcelKit.Column<StudentResponse>("Trạng thái", 12, s -> switch (s.relationshipStatus()) {
                    case ACTIVE -> "Đang học";
                    case PAUSED -> "Tạm nghỉ";
                    case ENDED -> "Đã nghỉ";
                })), listStudents(teacherId, filter));
    }

    /** Next free code "HV-nnnn" of the teacher (one more than the highest numeric HV code). */
    public String nextStudentCode(Long teacherId) {
        teacherStudentRepository.flush(); // codes assigned earlier in this transaction must be visible to the query
        int next = jdbc.sql("""
                        select coalesce(max(cast(substring(student_code from '^HV-([0-9]{1,6})$') as int)), 0) + 1
                        from identity.teacher_students where teacher_id = ?
                        """).param(teacherId).query(Integer.class).single();
        return "HV-" + String.format("%04d", next);
    }

    /**
     * studentId → metrics for every student of the teacher: average of all scores in the teacher's classes,
     * attendance rate and marks, absences in the last 30 days, unpaid and overdue tuition of issued invoices.
     */
    private Map<Long, StudentMetrics> metrics(Long teacherId) {
        Map<Long, BigDecimal> averages = new HashMap<>();
        jdbc.sql("""
                        select e.student_id, round(avg(s.score), 2) as average
                        from learning.grade_item_scores s
                        join classroom.class_enrollments e on e.id = s.enrollment_id
                        join learning.grade_items gi on gi.id = s.grade_item_id and gi.deleted_at is null
                        where e.teacher_id = ? group by e.student_id
                        """).param(teacherId)
                .query(rs -> {
                    averages.put(rs.getLong("student_id"), rs.getBigDecimal("average"));
                });
        Map<Long, long[]> attendance = new HashMap<>();
        jdbc.sql("""
                        select e.student_id, count(*) as marked,
                               count(*) filter (where a.attendance_status in ('PRESENT', 'LATE')) as attended,
                               count(*) filter (where a.attendance_status in ('ABSENT_EXCUSED', 'ABSENT_UNEXCUSED')
                                                  and cs.starts_at >= now() - interval '30 days') as recent_absences
                        from classroom.session_attendances a
                        join classroom.class_enrollments e on e.id = a.enrollment_id
                        join classroom.class_sessions cs on cs.id = a.session_id
                        where a.teacher_id = ? and cs.session_status <> 'CANCELLED' and cs.deleted_at is null
                        group by e.student_id
                        """).param(teacherId)
                .query(rs -> {
                    attendance.put(rs.getLong("student_id"),
                            new long[]{rs.getLong("marked"), rs.getLong("attended"), rs.getLong("recent_absences")});
                });
        Map<Long, long[]> debts = new HashMap<>();
        jdbc.sql("""
                        select student_id, coalesce(sum(remaining_amount), 0) as unpaid,
                               coalesce(sum(remaining_amount) filter (where is_overdue), 0) as overdue
                        from finance.tuition_invoice_balances_view
                        where teacher_id = ? and invoice_status in ('ISSUED', 'PARTIALLY_PAID')
                        group by student_id
                        """).param(teacherId)
                .query(rs -> {
                    debts.put(rs.getLong("student_id"), new long[]{rs.getLong("unpaid"), rs.getLong("overdue")});
                });
        Map<Long, StudentMetrics> result = new HashMap<>();
        java.util.Set<Long> ids = new java.util.HashSet<>(averages.keySet());
        ids.addAll(attendance.keySet());
        ids.addAll(debts.keySet());
        for (Long id : ids) {
            long[] a = attendance.getOrDefault(id, new long[3]);
            long[] d = debts.getOrDefault(id, new long[2]);
            Double rate = a[0] == 0 ? null : Math.round(a[1] * 1000.0 / a[0]) / 10.0;
            result.put(id, new StudentMetrics(averages.get(id), rate, a[0], a[2], d[0], d[1]));
        }
        return result;
    }

    /** Whether a student passes every non-null filter. */
    private static boolean matches(StudentResponse s, StudentFilter filter) {
        StudentMetrics m = s.metrics();
        if (filter.classId() != null && s.classes().stream().noneMatch(c -> c.classId().equals(filter.classId())
                && c.enrollmentStatus() != ClassEnrollment.Status.WITHDRAWN)) {
            return false;
        }
        if (StringUtils.hasText(filter.academic())) {
            boolean absent = m.absencesLast30Days() > 2;
            boolean ok = switch (filter.academic().toUpperCase(Locale.ROOT)) {
                case "GOOD" -> m.averageScore() != null && m.averageScore().compareTo(BigDecimal.valueOf(8)) >= 0;
                case "NEEDS_SUPPORT" -> absent || (m.averageScore() != null && m.averageScore().compareTo(new BigDecimal("6.5")) < 0);
                case "ABSENT" -> absent;
                default -> true;
            };
            if (!ok) {
                return false;
            }
        }
        if (StringUtils.hasText(filter.tuition())) {
            boolean ok = switch (filter.tuition().toUpperCase(Locale.ROOT)) {
                case "UNPAID" -> m.unpaidAmount() > 0;
                case "OVERDUE" -> m.overdueAmount() > 0;
                case "PAID" -> m.unpaidAmount() == 0;
                default -> true;
            };
            if (!ok) {
                return false;
            }
        }
        if (StringUtils.hasText(filter.keyword())) {
            String q = filter.keyword().trim().toLowerCase(Locale.ROOT);
            return java.util.stream.Stream.of(s.displayName(), s.studentCode(), s.guardianName(), s.guardianPhone())
                    .anyMatch(v -> v != null && v.toLowerCase(Locale.ROOT).contains(q));
        }
        return true;
    }

    /** Account-less student managed by the teacher ("management only" mode): no notifications at all. */
    @Transactional
    public StudentResponse createStudent(Long teacherId, CreateStudentRequest request) {
        planQuotaService.requireStudentSlot(teacherId);
        Student student = new Student();
        student.setDisplayName(request.displayName().trim());
        student.setDateOfBirth(request.dateOfBirth());
        student.setGuardianEmail(normalizeEmail(request.guardianEmail()));
        student.setCreatedByTeacherId(teacherId);
        studentRepository.save(student);

        TeacherStudent relation = new TeacherStudent();
        relation.setTeacherId(teacherId);
        relation.setStudentId(student.getId());
        relation.setPrivateNote(request.privateNote());
        relation.setGuardianName(blankToNull(request.guardianName()));
        relation.setGuardianPhone(blankToNull(request.guardianPhone()));
        relation.setStudentCode(StringUtils.hasText(request.studentCode())
                ? uniqueCode(teacherId, request.studentCode(), null) : nextStudentCode(teacherId));
        if (request.guardianConsentConfirmed()) {
            relation.setGuardianConsentConfirmedAt(Instant.now());
        }
        teacherStudentRepository.save(relation);

        if (request.classId() != null) {
            enroll(teacherId, request.classId(), new EnrollRequest(student.getId(), null));
        }
        return getStudent(teacherId, student.getId());
    }

    /**
     * Updates relationship fields (status, guardian notifications, private note); profile fields (name, birth date,
     * guardian email) only for managed profiles this teacher created. Making a non-active student active again counts
     * against the plan's active-student limit (400 when full).
     */
    @Transactional
    public StudentResponse updateStudent(Long teacherId, Long studentId, UpdateStudentRequest request) {
        TeacherStudent relation = requireRelation(teacherId, studentId);
        if (request.relationshipStatus() == TeacherStudentStatus.ACTIVE
                && relation.getRelationshipStatus() != TeacherStudentStatus.ACTIVE) {
            planQuotaService.requireStudentSlot(teacherId);
        }
        Student student = studentRepository.findById(studentId).orElseThrow();
        boolean ownsProfile = !student.hasAccount() && teacherId.equals(student.getCreatedByTeacherId());
        if (ownsProfile) {
            // The teacher may name only profiles they created; students with an account name themselves.
            if (StringUtils.hasText(request.displayName())) {
                student.setDisplayName(request.displayName().trim());
            }
            student.setDateOfBirth(request.dateOfBirth());
            student.setGuardianEmail(normalizeEmail(request.guardianEmail()));
        }
        if (request.relationshipStatus() != null) {
            relation.setRelationshipStatus(request.relationshipStatus());
            relation.setEndedAt(request.relationshipStatus() == TeacherStudentStatus.ENDED ? Instant.now() : null);
        }
        relation.setGuardianNotificationsEnabled(request.guardianNotificationsEnabled());
        relation.setPrivateNote(request.privateNote());
        if (request.studentCode() != null) {
            relation.setStudentCode(request.studentCode().isBlank() ? null : uniqueCode(teacherId, request.studentCode(), relation.getId()));
        }
        if (request.guardianName() != null) {
            relation.setGuardianName(blankToNull(request.guardianName()));
        }
        if (request.guardianPhone() != null) {
            relation.setGuardianPhone(blankToNull(request.guardianPhone()));
        }
        return getStudent(teacherId, studentId);
    }

    /**
     * Merges a teacher-created account-less profile into another profile of the same teacher (typically the
     * student's own account): classes, attendance, invoices, grades, test results and shared materials move over,
     * then the duplicate is removed. Refused while both profiles attend the same class.
     */
    @Transactional
    public StudentResponse mergeStudents(Long teacherId, Long sourceStudentId, Long targetStudentId) {
        if (sourceStudentId.equals(targetStudentId)) {
            throw ApiException.badRequest("Chọn hai hồ sơ khác nhau");
        }
        TeacherStudent sourceRelation = requireRelation(teacherId, sourceStudentId);
        TeacherStudent targetRelation = requireRelation(teacherId, targetStudentId);
        Student source = studentRepository.findById(sourceStudentId).orElseThrow();
        Student target = studentRepository.findById(targetStudentId).filter(s -> s.getDeletedAt() == null)
                .orElseThrow(() -> ApiException.notFound("học viên"));
        if (source.hasAccount() || !teacherId.equals(source.getCreatedByTeacherId())) {
            throw ApiException.badRequest("Chỉ gộp được hồ sơ không tài khoản do chính bạn tạo");
        }
        List<ClassEnrollment> sourceEnrollments = enrollmentRepository.findByTeacherIdAndStudentIdAndDeletedAtIsNull(teacherId, sourceStudentId);
        List<ClassEnrollment> targetEnrollments = enrollmentRepository.findByTeacherIdAndStudentIdAndDeletedAtIsNull(teacherId, targetStudentId);
        for (ClassEnrollment enrollment : sourceEnrollments) {
            boolean clash = targetEnrollments.stream().anyMatch(t -> t.getClassId().equals(enrollment.getClassId()));
            if (clash) {
                String className = classroomRepository.findById(enrollment.getClassId()).map(Classroom::getClassName).orElse("");
                throw ApiException.badRequest("Cả hai hồ sơ đều có trong lớp " + className
                        + ". Hãy cho một hồ sơ nghỉ lớp đó (hoặc xoá khỏi lớp) trước khi gộp.");
            }
        }
        sourceEnrollments.forEach(e -> e.setStudentId(targetStudentId));
        enrollmentRepository.flush();
        // Tables owned by other modules: plain SQL after the flush above (none of these rows are loaded here).
        jdbc.sql("update finance.tuition_invoices set student_id = ? where student_id = ? and teacher_id = ?")
                .params(targetStudentId, sourceStudentId, teacherId).update();
        jdbc.sql("""
                        update learning.test_attempts a set matched_student_id = ?
                        where a.matched_student_id = ? and a.test_id in (select id from learning.tests where teacher_id = ?)
                        """).params(targetStudentId, sourceStudentId, teacherId).update();
        jdbc.sql("""
                        insert into learning.material_student_shares (material_id, student_id, shared_at)
                        select ms.material_id, ?, ms.shared_at from learning.material_student_shares ms
                        join learning.materials m on m.id = ms.material_id and m.teacher_id = ?
                        where ms.student_id = ? on conflict do nothing
                        """).params(targetStudentId, teacherId, sourceStudentId).update();
        jdbc.sql("""
                        delete from learning.material_student_shares ms using learning.materials m
                        where m.id = ms.material_id and m.teacher_id = ? and ms.student_id = ?
                        """).params(teacherId, sourceStudentId).update();
        jdbc.sql("update identity.student_profile_claim_invites set revoked_at = now() where student_id = ? and used_at is null and revoked_at is null")
                .param(sourceStudentId).update();

        if (StringUtils.hasText(sourceRelation.getPrivateNote())) {
            String merged = StringUtils.hasText(targetRelation.getPrivateNote())
                    ? targetRelation.getPrivateNote() + "\n" + sourceRelation.getPrivateNote() : sourceRelation.getPrivateNote();
            targetRelation.setPrivateNote(merged);
        }
        if (targetRelation.getGuardianConsentConfirmedAt() == null) {
            targetRelation.setGuardianConsentConfirmedAt(sourceRelation.getGuardianConsentConfirmedAt());
        }
        if (targetRelation.getGuardianName() == null && targetRelation.getGuardianPhone() == null) {
            targetRelation.setGuardianName(sourceRelation.getGuardianName());
            targetRelation.setGuardianPhone(sourceRelation.getGuardianPhone());
        }
        sourceRelation.setRelationshipStatus(TeacherStudentStatus.ENDED);
        sourceRelation.setEndedAt(Instant.now());
        source.setDeletedAt(Instant.now());
        auditLogService.record(teacherId, teacherId, "STUDENTS_MERGED", "students", targetStudentId,
                Map.of("sourceStudentId", sourceStudentId, "sourceName", source.getDisplayName()),
                Map.of("targetStudentId", targetStudentId, "movedEnrollments", sourceEnrollments.size()));
        return getStudent(teacherId, targetStudentId);
    }

    /**
     * Enrolls a linked student into an open class, enforcing capacity and no duplicate enrollment, and notifies the
     * student. A student the teacher had ended is made active again first, within the plan's active-student limit.
     */
    @Transactional
    public RosterEntryResponse enroll(Long teacherId, Long classId, EnrollRequest request) {
        Classroom classroom = access.requireClass(teacherId, classId);
        if (classroom.getClassStatus() == ClassStatus.CANCELLED || classroom.getClassStatus() == ClassStatus.ENDED) {
            throw ApiException.badRequest("Lớp đã kết thúc hoặc đã huỷ");
        }
        TeacherStudent relation = requireRelation(teacherId, request.studentId());
        if (enrollmentRepository.findCurrent(classId, request.studentId()).isPresent()) {
            throw ApiException.conflict("Học viên đã ở trong lớp này");
        }
        if (classroom.getCapacity() != null && enrollmentRepository.countByClassIdAndEnrollmentStatusAndDeletedAtIsNull(
                classId, ClassEnrollment.Status.ACTIVE) >= classroom.getCapacity()) {
            throw ApiException.badRequest("Lớp đã đủ sĩ số (" + classroom.getCapacity() + " học viên)");
        }
        if (relation.getRelationshipStatus() == TeacherStudentStatus.ENDED) {
            planQuotaService.requireStudentSlot(teacherId);
            relation.setRelationshipStatus(TeacherStudentStatus.ACTIVE);
            relation.setEndedAt(null);
        }
        ClassEnrollment enrollment = new ClassEnrollment();
        enrollment.setTeacherId(teacherId);
        enrollment.setClassId(classId);
        enrollment.setStudentId(request.studentId());
        LocalDate today = LocalDate.now(properties.zoneId());
        enrollment.setEnrolledOn(request.enrolledOn() != null ? request.enrolledOn() : today);
        enrollmentRepository.save(enrollment);

        Student student = studentRepository.findById(request.studentId()).orElseThrow();
        notificationService.notify(student.getUserId(), "CLASS_ENROLLED", "Bạn đã được thêm vào lớp " + classroom.getClassName(),
                null, "/learn/schedule");
        return toRoster(enrollment, student, List.of());
    }

    /**
     * Marks the enrollment WITHDRAWN as of {@code leftOn} (null = today); calling it again on a withdrawn enrollment
     * updates the date. Attendance and existing invoices are kept unchanged.
     *
     * @throws ApiException 404 when the enrollment is not the teacher's; 400 when the date is in the future or before
     *                      the enrollment date
     */
    @Transactional
    public void withdraw(Long teacherId, Long enrollmentId, LocalDate leftOn) {
        ClassEnrollment enrollment = access.requireEnrollment(teacherId, enrollmentId);
        LocalDate today = LocalDate.now(properties.zoneId());
        LocalDate date = leftOn != null ? leftOn : today;
        if (date.isAfter(today)) {
            throw ApiException.badRequest("Ngày nghỉ không được ở tương lai");
        }
        if (enrollment.getEnrolledOn() != null && date.isBefore(enrollment.getEnrolledOn())) {
            throw ApiException.badRequest("Ngày nghỉ phải từ ngày vào lớp ("
                    + enrollment.getEnrolledOn().format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + ")");
        }
        enrollment.setEnrollmentStatus(ClassEnrollment.Status.WITHDRAWN);
        enrollment.setLeftOn(date);
    }

    /** Switches an enrollment between ACTIVE and PAUSED; withdrawn enrollments cannot change. */
    @Transactional
    public void setEnrollmentPaused(Long teacherId, Long enrollmentId, boolean paused) {
        ClassEnrollment enrollment = access.requireEnrollment(teacherId, enrollmentId);
        if (enrollment.getEnrollmentStatus() == ClassEnrollment.Status.WITHDRAWN) {
            throw ApiException.badRequest("Học viên đã rời lớp");
        }
        enrollment.setEnrollmentStatus(paused ? ClassEnrollment.Status.PAUSED : ClassEnrollment.Status.ACTIVE);
    }

    /** Class roster (withdrawn students last) with present/absent counts per enrollment. */
    @Transactional(readOnly = true)
    public List<RosterEntryResponse> roster(Long teacherId, Long classId) {
        access.requireClass(teacherId, classId);
        List<ClassEnrollment> enrollments = enrollmentRepository.findByClassIdAndDeletedAtIsNull(classId);
        Map<Long, Student> students = studentRepository.findAllById(enrollments.stream().map(ClassEnrollment::getStudentId).toList())
                .stream().collect(Collectors.toMap(Student::getId, Function.identity()));
        List<SessionAttendance> attendances = attendanceRepository.findByEnrollmentIdIn(
                enrollments.stream().map(ClassEnrollment::getId).toList());
        return enrollments.stream()
                .map(e -> toRoster(e, students.get(e.getStudentId()),
                        attendances.stream().filter(a -> a.getEnrollmentId().equals(e.getId())).toList()))
                .sorted(Comparator.comparing((RosterEntryResponse r) -> r.enrollmentStatus() == ClassEnrollment.Status.WITHDRAWN)
                        .thenComparing(RosterEntryResponse::displayName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /**
     * Teacher resets the password of a username-only student (no email to recover by themselves).
     * The teacher never sees or chooses the long-term password: a one-time password forces a change at login.
     */
    @Transactional
    public TemporaryPasswordResponse resetStudentPassword(Long teacherId, Long studentId) {
        requireRelation(teacherId, studentId);
        boolean inMyActiveClass = enrollmentRepository.findByTeacherIdAndStudentIdAndDeletedAtIsNull(teacherId, studentId)
                .stream().anyMatch(e -> e.getEnrollmentStatus() != ClassEnrollment.Status.WITHDRAWN);
        if (!inMyActiveClass) {
            throw ApiException.badRequest("Chỉ đặt lại mật khẩu cho học viên đang học trong lớp của bạn");
        }
        Student student = studentRepository.findById(studentId).orElseThrow();
        if (!student.hasAccount()) {
            throw ApiException.badRequest("Học viên chưa có tài khoản");
        }
        User user = userRepository.findById(student.getUserId()).orElseThrow();
        if (user.getEmail() != null) {
            throw ApiException.badRequest("Học viên đăng nhập bằng email/Google, hãy dùng chức năng quên mật khẩu");
        }
        temporaryPasswordRepository.findFirstByStudentUserIdAndUsedAtIsNullAndRevokedAtIsNull(user.getId())
                .ifPresent(old -> {
                    old.setRevokedAt(Instant.now());
                    temporaryPasswordRepository.flush();
                });
        String temporary = SecureTokens.readableCode(8).toLowerCase(Locale.ROOT);
        StudentTemporaryPassword record = new StudentTemporaryPassword();
        record.setStudentUserId(user.getId());
        record.setIssuedByTeacherId(teacherId);
        record.setTemporaryPasswordHash(passwordEncoder.encode(temporary));
        record.setExpiresAt(Instant.now().plus(TEMPORARY_PASSWORD_MINUTES, ChronoUnit.MINUTES));
        temporaryPasswordRepository.save(record);
        refreshTokenRepository.revokeAllForUser(user.getId(), Instant.now());
        user.setLockedUntil(null);
        user.setFailedLoginCount(0);
        auditLogService.record(teacherId, teacherId, "STUDENT_PASSWORD_RESET", "users", user.getId(), null, null);
        return new TemporaryPasswordResponse(temporary, record.getExpiresAt());
    }

    /** One-time code so a student account can take over a profile the teacher created. */
    @Transactional
    public ClaimInviteResponse createClaimInvite(Long teacherId, Long studentId) {
        requireRelation(teacherId, studentId);
        Student student = studentRepository.findById(studentId).orElseThrow();
        if (student.hasAccount() || !teacherId.equals(student.getCreatedByTeacherId())) {
            throw ApiException.badRequest("Chỉ tạo mã cho hồ sơ học viên bạn tạo và chưa có tài khoản");
        }
        String code = SecureTokens.readableCode(8);
        StudentProfileClaimInvite invite = new StudentProfileClaimInvite();
        invite.setStudentId(studentId);
        invite.setTeacherId(teacherId);
        invite.setTokenHash(SecureTokens.sha256Hex(code));
        invite.setExpiresAt(Instant.now().plus(CLAIM_INVITE_DAYS, ChronoUnit.DAYS));
        claimInviteRepository.save(invite);
        return new ClaimInviteResponse(code, invite.getExpiresAt());
    }

    /** Pending join requests for the teacher's classes with class and student names. */
    @Transactional(readOnly = true)
    public List<JoinRequestResponse> pendingJoinRequests(Long teacherId) {
        List<ClassJoinRequest> requests = joinRequestRepository.findPendingForTeacher(teacherId);
        Map<Long, String> classNames = classroomRepository.findByTeacherIdAndDeletedAtIsNullOrderByCreatedAtDesc(teacherId)
                .stream().collect(Collectors.toMap(Classroom::getId, Classroom::getClassName));
        Map<Long, Student> students = studentRepository.findAllById(requests.stream().map(ClassJoinRequest::getStudentId).toList())
                .stream().collect(Collectors.toMap(Student::getId, Function.identity()));
        return requests.stream().map(r -> new JoinRequestResponse(r.getId(), r.getClassId(), classNames.get(r.getClassId()),
                r.getStudentId(), students.get(r.getStudentId()).getDisplayName(), r.getCreatedAt())).toList();
    }

    /**
     * Approves a pending join request (links the student within the plan limit and enrolls them) or rejects it with a
     * reason; the student is notified either way.
     */
    @Transactional
    public void reviewJoinRequest(Long teacherId, Long requestId, ReviewJoinRequest review) {
        ClassJoinRequest request = joinRequestRepository.findById(requestId)
                .orElseThrow(() -> ApiException.notFound("yêu cầu vào lớp"));
        Classroom classroom = access.requireClass(teacherId, request.getClassId());
        if (request.getRequestStatus() != ClassJoinRequest.Status.PENDING) {
            throw ApiException.badRequest("Yêu cầu đã được xử lý");
        }
        request.setReviewedAt(Instant.now());
        request.setReviewedByUserId(teacherId);
        Student student = studentRepository.findById(request.getStudentId()).orElseThrow();
        if (!review.approve()) {
            request.setRequestStatus(ClassJoinRequest.Status.REJECTED);
            request.setRejectionReason(review.reason());
            notificationService.notify(student.getUserId(), "JOIN_REQUEST_REJECTED",
                    "Yêu cầu vào lớp " + classroom.getClassName() + " chưa được chấp nhận", review.reason(), "/learn/join");
            return;
        }
        if (!teacherStudentRepository.existsByTeacherIdAndStudentId(teacherId, student.getId())) {
            planQuotaService.requireStudentSlot(teacherId);
            TeacherStudent relation = new TeacherStudent();
            relation.setTeacherId(teacherId);
            relation.setStudentId(student.getId());
            relation.setStudentCode(nextStudentCode(teacherId));
            teacherStudentRepository.save(relation);
        }
        request.setRequestStatus(ClassJoinRequest.Status.APPROVED);
        enroll(teacherId, classroom.getId(), new EnrollRequest(student.getId(), null));
    }

    /** Loads the teacher–student link; 404 when the student does not belong to the teacher. */
    private TeacherStudent requireRelation(Long teacherId, Long studentId) {
        return teacherStudentRepository.findByTeacherIdAndStudentId(teacherId, studentId)
                .orElseThrow(() -> ApiException.notFound("học viên"));
    }

    /**
     * Maps a student to the teacher-facing DTO; birth date and guardian email are shown only for profiles this teacher
     * manages.
     */
    /** studentId → EMAIL / USERNAME for students with an account, loaded in one query; account-less students are absent. */
    private Map<Long, String> loginMethods(Collection<Student> students) {
        Map<Long, Long> studentByUser = students.stream().filter(Student::hasAccount)
                .collect(Collectors.toMap(Student::getUserId, Student::getId, (a, b) -> a));
        Map<Long, String> result = new HashMap<>();
        if (!studentByUser.isEmpty()) {
            for (User u : userRepository.findAllById(studentByUser.keySet())) {
                result.put(studentByUser.get(u.getId()), u.getEmail() != null ? "EMAIL" : "USERNAME");
            }
        }
        return result;
    }

    /** Builds the list/detail DTO from preloaded data (login method and the student's enrollments with this teacher). */
    private StudentResponse toResponse(Long teacherId, TeacherStudent relation, Student student, Map<Long, String> classNames,
                                       StudentMetrics metrics, String loginMethod, List<ClassEnrollment> enrollments) {
        List<StudentClassInfo> classes = enrollments
                .stream().map(e -> new StudentClassInfo(e.getId(), e.getClassId(), classNames.get(e.getClassId()),
                        e.getEnrollmentStatus(), e.getEnrolledOn())).toList();
        boolean createdByMe = teacherId.equals(student.getCreatedByTeacherId()) && !student.hasAccount();
        return new StudentResponse(student.getId(), student.getDisplayName(), student.hasAccount(), loginMethod, createdByMe,
                createdByMe ? student.getDateOfBirth() : null, createdByMe ? student.getGuardianEmail() : null,
                relation.getRelationshipStatus(), relation.isGuardianNotificationsEnabled(), relation.getPrivateNote(),
                relation.getStartedAt(), classes, relation.getStudentCode(), relation.getGuardianName(),
                relation.getGuardianPhone(), metrics);
    }

    /** Trimmed code that no other student of the teacher uses (case-insensitive); 409 otherwise. */
    private String uniqueCode(Long teacherId, String code, Long ownRelationId) {
        String clean = code.trim();
        boolean taken = teacherStudentRepository.findByTeacherIdOrderByCreatedAtDesc(teacherId).stream()
                .anyMatch(r -> !r.getId().equals(ownRelationId) && r.getStudentCode() != null
                        && r.getStudentCode().equalsIgnoreCase(clean));
        if (taken) {
            throw ApiException.conflict("Mã học viên " + clean + " đã được dùng");
        }
        return clean;
    }

    /** Trimmed value, or null when blank. */
    private static String blankToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    /** Roster row with present (PRESENT or LATE) and absent counts. */
    private static RosterEntryResponse toRoster(ClassEnrollment e, Student student, List<SessionAttendance> attendances) {
        long present = attendances.stream().filter(a -> a.getAttendanceStatus() == SessionAttendance.Status.PRESENT
                || a.getAttendanceStatus() == SessionAttendance.Status.LATE).count();
        return new RosterEntryResponse(e.getId(), e.getStudentId(), student.getDisplayName(), student.hasAccount(),
                e.getEnrollmentStatus(), e.getEnrolledOn(), e.getLeftOn(), present, attendances.size() - present);
    }

    /** Trims and lower-cases an email; blank becomes null. */
    private static String normalizeEmail(String email) {
        return StringUtils.hasText(email) ? email.trim().toLowerCase(Locale.ROOT) : null;
    }
}
