package org.example.be.service.portal;

import lombok.RequiredArgsConstructor;
import org.example.be.auth.entity.User;
import org.example.be.auth.repository.UserRepository;
import org.example.be.entity.classroom.AbsenceRequest;
import org.example.be.entity.classroom.ClassEnrollment;
import org.example.be.entity.classroom.ClassJoinCode;
import org.example.be.entity.classroom.ClassJoinRequest;
import org.example.be.entity.classroom.ClassSession;
import org.example.be.entity.classroom.ClassStatus;
import org.example.be.entity.classroom.Classroom;
import org.example.be.entity.classroom.SessionAttendance;
import org.example.be.entity.classroom.Subject;
import org.example.be.repository.classroom.AbsenceRequestRepository;
import org.example.be.repository.classroom.ClassEnrollmentRepository;
import org.example.be.repository.classroom.ClassJoinCodeRepository;
import org.example.be.repository.classroom.ClassJoinRequestRepository;
import org.example.be.repository.classroom.ClassSessionRepository;
import org.example.be.repository.classroom.ClassroomRepository;
import org.example.be.repository.classroom.SessionAttendanceRepository;
import org.example.be.repository.classroom.SubjectRepository;
import org.example.be.service.classroom.ClassroomService;
import org.example.be.exception.ApiException;
import org.example.be.util.SecureTokens;
import org.example.be.dto.finance.FinanceDtos.InvoiceResponse;
import org.example.be.service.finance.InvoiceService;
import org.example.be.service.finance.PrepaidPackageService;
import org.example.be.service.notification.NotificationService;
import org.example.be.dto.portal.PortalDtos.MyJoinRequestResponse;
import org.example.be.dto.portal.PortalDtos.ProfileResponse;
import org.example.be.dto.portal.PortalDtos.StudentAttendanceResponse;
import org.example.be.dto.portal.PortalDtos.StudentAttendanceRow;
import org.example.be.dto.portal.PortalDtos.StudentClassResponse;
import org.example.be.dto.portal.PortalDtos.StudentOverviewResponse;
import org.example.be.dto.portal.PortalDtos.StudentPackageResponse;
import org.example.be.dto.portal.PortalDtos.StudentSessionResponse;
import org.example.be.dto.portal.PortalDtos.StudentTuitionSummaryResponse;
import org.example.be.dto.portal.PortalDtos.UpdateProfileRequest;
import org.example.be.entity.user.Student;
import org.example.be.entity.user.StudentProfileClaimInvite;
import org.example.be.entity.user.TeacherProfile;
import org.example.be.repository.user.StudentProfileClaimInviteRepository;
import org.example.be.repository.user.StudentRepository;
import org.example.be.repository.user.TeacherProfileRepository;
import org.example.be.repository.user.TeacherStudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.example.be.dto.classroom.ClassroomDtos.WeeklySlotResponse;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Everything here is scoped to the logged-in student (parents use the same account). */
@Service
@RequiredArgsConstructor
public class StudentPortalService {

    private final StudentRepository studentRepository;
    private final UserRepository userRepository;
    private final TeacherProfileRepository teacherProfileRepository;
    private final TeacherStudentRepository teacherStudentRepository;
    private final StudentProfileClaimInviteRepository claimInviteRepository;
    private final ClassEnrollmentRepository enrollmentRepository;
    private final ClassroomRepository classroomRepository;
    private final SubjectRepository subjectRepository;
    private final ClassSessionRepository sessionRepository;
    private final SessionAttendanceRepository attendanceRepository;
    private final ClassJoinCodeRepository joinCodeRepository;
    private final ClassJoinRequestRepository joinRequestRepository;
    private final ClassroomService classroomService;
    private final InvoiceService invoiceService;
    private final PrepaidPackageService prepaidPackageService;
    private final NotificationService notificationService;
    private final AbsenceRequestRepository absenceRequestRepository;

    /** Student profile of the signed-in account; 404 when missing. */
    public Student requireStudent(Long userId) {
        return studentRepository.findByUserId(userId).orElseThrow(() -> ApiException.notFound("hồ sơ học viên"));
    }

    /**
     * Overview: number of current classes, unpaid/overdue tuition, attendance counts and up to 6 sessions in the next 7
     * days.
     */
    @Transactional(readOnly = true)
    public StudentOverviewResponse overview(Long userId) {
        Student student = requireStudent(userId);
        List<InvoiceResponse> invoices = invoiceService.forStudent(student.getId());
        List<InvoiceResponse> unpaid = invoices.stream().filter(i -> i.remainingAmount() > 0).toList();
        List<Long> enrollmentIds = currentEnrollments(student.getId()).stream().map(ClassEnrollment::getId).toList();
        List<SessionAttendance> attendances = attendanceRepository.findByEnrollmentIdIn(enrollmentIds);
        long attended = attendances.stream().filter(a -> a.getAttendanceStatus() == SessionAttendance.Status.PRESENT
                || a.getAttendanceStatus() == SessionAttendance.Status.LATE).count();
        Instant now = Instant.now();
        List<StudentSessionResponse> upcoming = sessions(userId, now, now.plus(7, ChronoUnit.DAYS)).stream()
                .filter(s -> s.sessionStatus() != ClassSession.Status.CANCELLED).limit(6).toList();
        return new StudentOverviewResponse(student.getDisplayName(), enrollmentIds.size(),
                unpaid.stream().mapToLong(InvoiceResponse::remainingAmount).sum(), unpaid.size(),
                (int) unpaid.stream().filter(InvoiceResponse::overdue).count(), attended, attendances.size(), upcoming);
    }

    /** Session balance of each prepaid-package class the student attends. */
    @Transactional(readOnly = true)
    public List<StudentPackageResponse> packages(Long userId) {
        Student student = requireStudent(userId);
        List<ClassEnrollment> enrollments = currentEnrollments(student.getId());
        Map<Long, Classroom> classes = classesById(enrollments);
        return enrollments.stream()
                .flatMap(e -> prepaidPackageService.balance(e).stream().map(b -> {
                    Classroom c = classes.get(e.getClassId());
                    return new StudentPackageResponse(c.getId(), c.getClassName(), teacherName(c.getTeacherId()),
                            b.purchasedSessions(), b.usedSessions(), b.adjustedSessions(), b.remainingSessions());
                }))
                .toList();
    }

    /** Current (not withdrawn) classes with subject, teacher, weekly slots and meeting link. */
    @Transactional(readOnly = true)
    public List<StudentClassResponse> classes(Long userId) {
        Student student = requireStudent(userId);
        List<ClassEnrollment> enrollments = currentEnrollments(student.getId());
        Map<Long, Classroom> classes = classesById(enrollments);
        Map<Long, String> subjects = subjectRepository.findAllById(classes.values().stream().map(Classroom::getSubjectId)
                        .filter(java.util.Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(Subject::getId, Subject::getSubjectName));
        Map<Long, List<WeeklySlotResponse>> slots = classroomService.currentSlots(List.copyOf(classes.keySet()));
        Map<Long, String> teacherNames = new HashMap<>();
        return enrollments.stream().map(e -> {
            Classroom c = classes.get(e.getClassId());
            return new StudentClassResponse(c.getId(), c.getClassName(), subjects.get(c.getSubjectId()),
                    teacherNames.computeIfAbsent(c.getTeacherId(), this::teacherName),
                    e.getEnrollmentStatus(), slots.getOrDefault(c.getId(), List.of()), c.getDefaultMeetingUrl());
        }).toList();
    }

    /** Sessions of all the student's classes (across teachers), flagging overlaps between classes. */
    @Transactional(readOnly = true)
    public List<StudentSessionResponse> sessions(Long userId, Instant from, Instant to) {
        Student student = requireStudent(userId);
        List<ClassEnrollment> enrollments = currentEnrollments(student.getId());
        if (enrollments.isEmpty()) {
            return List.of();
        }
        Map<Long, Classroom> classes = classesById(enrollments);
        Map<Long, Long> enrollmentByClass = enrollments.stream()
                .collect(Collectors.toMap(ClassEnrollment::getClassId, ClassEnrollment::getId, (a, b) -> a));
        List<ClassSession> sessions = sessionRepository.findForClassesInRange(classes.keySet(), from, to).stream()
                .filter(s -> {
                    ClassEnrollment e = enrollments.stream().filter(en -> en.getClassId().equals(s.getClassId())).findFirst().orElseThrow();
                    return !s.getStartsAt().isBefore(e.getEnrolledOn().atStartOfDay(java.time.ZoneId.of(classes.get(s.getClassId()).getTimezone())).toInstant());
                }).toList();
        Map<Long, SessionAttendance> myAttendance = attendanceRepository.findBySessionIdIn(sessions.stream().map(ClassSession::getId).toList())
                .stream().filter(a -> a.getEnrollmentId().equals(enrollmentByClass.get(a.getClassId())))
                .collect(Collectors.toMap(SessionAttendance::getSessionId, Function.identity(), (a, b) -> a));
        // latest absence request per session (the list is newest first)
        Map<Long, AbsenceRequest> myRequests = absenceRequestRepository.findByEnrollmentIdInOrderByCreatedAtDesc(
                        enrollments.stream().map(ClassEnrollment::getId).toList()).stream()
                .collect(Collectors.toMap(AbsenceRequest::getSessionId, Function.identity(), (newer, older) -> newer));
        Set<Long> overlapping = overlappingAcrossClasses(sessions);
        List<StudentSessionResponse> result = new ArrayList<>();
        for (ClassSession s : sessions) {
            Classroom c = classes.get(s.getClassId());
            SessionAttendance a = myAttendance.get(s.getId());
            AbsenceRequest request = myRequests.get(s.getId());
            result.add(new StudentSessionResponse(s.getId(), c.getId(), c.getClassName(), teacherName(c.getTeacherId()),
                    s.getSessionType(), s.getSessionStatus(), s.getStartsAt(), s.getEndsAt(), s.getLessonTopic(),
                    s.getMeetingUrl(), a != null ? a.getAttendanceStatus() : null, overlapping.contains(s.getId()),
                    s.getLocation() != null ? s.getLocation() : c.getLocation(), a != null ? a.getNote() : null,
                    request != null ? request.getRequestStatus() : null));
        }
        result.sort(Comparator.comparing(StudentSessionResponse::startsAt));
        return result;
    }

    /** Issued invoices of the student from every teacher. */
    @Transactional(readOnly = true)
    public List<InvoiceResponse> invoices(Long userId) {
        return invoiceService.forStudent(requireStudent(userId).getId());
    }

    /**
     * Sends a join request for an active class that accepts requests; rejects duplicates and names already used in the
     * class, and notifies the teacher.
     */
    @Transactional
    public MyJoinRequestResponse requestToJoin(Long userId, String rawCode) {
        Student student = requireStudent(userId);
        String code = rawCode.trim().toUpperCase(Locale.ROOT);
        ClassJoinCode joinCode = joinCodeRepository.findByJoinCodeAndActiveTrue(code)
                .orElseThrow(() -> ApiException.badRequest("Mã lớp không đúng hoặc đã hết hiệu lực"));
        Classroom classroom = classroomRepository.findById(joinCode.getClassId()).orElseThrow();
        if (classroom.getDeletedAt() != null || classroom.getClassStatus() == ClassStatus.CANCELLED
                || classroom.getClassStatus() == ClassStatus.ENDED || !classroom.isAcceptingJoinRequests()) {
            throw ApiException.badRequest("Lớp hiện không nhận học viên mới");
        }
        if (enrollmentRepository.findCurrent(classroom.getId(), student.getId()).isPresent()) {
            throw ApiException.conflict("Bạn đã ở trong lớp này");
        }
        if (joinRequestRepository.existsByClassIdAndStudentIdAndRequestStatus(classroom.getId(), student.getId(),
                ClassJoinRequest.Status.PENDING)) {
            throw ApiException.conflict("Bạn đã gửi yêu cầu, vui lòng chờ giáo viên duyệt");
        }
        ensureUniqueNameInClass(classroom.getId(), student.getId(), student.getDisplayName());
        ClassJoinRequest request = new ClassJoinRequest();
        request.setClassId(classroom.getId());
        request.setStudentId(student.getId());
        joinRequestRepository.save(request);
        notificationService.notify(classroom.getTeacherId(), "JOIN_REQUEST_RECEIVED",
                student.getDisplayName() + " xin vào lớp " + classroom.getClassName(), null, "/app/students");
        return toJoinResponse(request, classroom);
    }

    /** The student's join requests, newest first. */
    @Transactional(readOnly = true)
    public List<MyJoinRequestResponse> joinRequests(Long userId) {
        Student student = requireStudent(userId);
        return joinRequestRepository.findByStudentIdOrderByCreatedAtDesc(student.getId()).stream()
                .map(r -> toJoinResponse(r, classroomRepository.findById(r.getClassId()).orElseThrow())).toList();
    }

    /**
     * Takes over a teacher-created profile. Allowed only while the caller's own profile has no teacher yet
     * (merging two histories is out of scope for the MVP).
     */
    @Transactional
    public ProfileResponse claimProfile(Long userId, String rawCode) {
        Student own = requireStudent(userId);
        StudentProfileClaimInvite invite = claimInviteRepository.findByTokenHash(SecureTokens.sha256Hex(rawCode.trim().toUpperCase(Locale.ROOT)))
                .filter(i -> i.getUsedAt() == null && i.getRevokedAt() == null && i.getExpiresAt().isAfter(Instant.now()))
                .orElseThrow(() -> ApiException.badRequest("Mã nhận hồ sơ không đúng hoặc đã hết hạn"));
        Student target = studentRepository.findById(invite.getStudentId()).orElseThrow();
        if (target.hasAccount()) {
            throw ApiException.badRequest("Hồ sơ này đã có tài khoản");
        }
        if (!teacherStudentRepository.findByStudentId(own.getId()).isEmpty()) {
            throw ApiException.badRequest("Tài khoản của bạn đã có dữ liệu với giáo viên khác; chức năng gộp hồ sơ chưa hỗ trợ. "
                    + "Vui lòng liên hệ giáo viên.");
        }
        String chosenName = own.getDisplayName();
        String guardianEmail = own.getGuardianEmail();
        // The caller's fresh profile has no teacher data: move its pending join requests, then drop it.
        joinRequestRepository.findByStudentIdOrderByCreatedAtDesc(own.getId()).forEach(r -> r.setStudentId(target.getId()));
        joinRequestRepository.flush();
        studentRepository.delete(own);
        studentRepository.flush();
        target.setUserId(userId);
        target.setClaimedAt(Instant.now());
        target.setDisplayName(chosenName); // after claiming, the student names themselves
        if (guardianEmail != null) {
            target.setGuardianEmail(guardianEmail);
        }
        invite.setUsedAt(Instant.now());
        invite.setUsedByUserId(userId);
        return profile(userId);
    }

    /** Profile with login method, username and email. */
    @Transactional(readOnly = true)
    public ProfileResponse profile(Long userId) {
        Student student = requireStudent(userId);
        User user = userRepository.findById(userId).orElseThrow();
        return new ProfileResponse(student.getDisplayName(), student.getGuardianEmail(),
                user.getEmail() != null ? "EMAIL" : "USERNAME", user.getUsername(), user.getEmail());
    }

    /** The display name belongs to the student; it must stay unique inside each of their classes. */
    @Transactional
    public ProfileResponse updateProfile(Long userId, UpdateProfileRequest request) {
        Student student = requireStudent(userId);
        String name = request.displayName().trim();
        for (ClassEnrollment e : currentEnrollments(student.getId())) {
            ensureUniqueNameInClass(e.getClassId(), student.getId(), name);
        }
        student.setDisplayName(name);
        student.setGuardianEmail(StringUtils.hasText(request.guardianEmail())
                ? request.guardianEmail().trim().toLowerCase(Locale.ROOT) : null);
        return profile(userId);
    }

    /**
     * Rejects joining when another current student of the class has the same display name (teachers could not tell them
     * apart).
     */
    private void ensureUniqueNameInClass(Long classId, Long studentId, String name) {
        List<Long> others = enrollmentRepository.findCurrentByClassId(classId).stream()
                .map(ClassEnrollment::getStudentId).filter(id -> !id.equals(studentId)).toList();
        boolean taken = studentRepository.findAllById(others).stream()
                .anyMatch(s -> s.getDisplayName().equalsIgnoreCase(name));
        if (taken) {
            String className = classroomRepository.findById(classId).map(Classroom::getClassName).orElse("");
            throw ApiException.conflict("Lớp " + className + " đã có bạn tên \"" + name
                    + "\". Hãy thêm chi tiết để phân biệt, ví dụ \"" + name + " A\".");
        }
    }

    /** Non-deleted, not withdrawn enrollments of the student. */
    private List<ClassEnrollment> currentEnrollments(Long studentId) {
        return enrollmentRepository.findByStudentIdAndDeletedAtIsNull(studentId).stream()
                .filter(e -> e.getEnrollmentStatus() != ClassEnrollment.Status.WITHDRAWN).toList();
    }

    /** Non-deleted classes of the given enrollments by id. */
    private Map<Long, Classroom> classesById(List<ClassEnrollment> enrollments) {
        return classroomRepository.findAllById(enrollments.stream().map(ClassEnrollment::getClassId).toList()).stream()
                .filter(c -> c.getDeletedAt() == null)
                .collect(Collectors.toMap(Classroom::getId, Function.identity()));
    }

    /** Teacher's display name. */
    private String teacherName(Long teacherId) {
        return teacherProfileRepository.findById(teacherId).map(TeacherProfile::getFullName).orElse(null);
    }

    /** Maps a join request to the student-facing DTO. */
    private MyJoinRequestResponse toJoinResponse(ClassJoinRequest r, Classroom c) {
        return new MyJoinRequestResponse(r.getId(), c.getClassName(), teacherName(c.getTeacherId()), r.getRequestStatus(),
                r.getRejectionReason(), r.getCreatedAt());
    }

    /** Ids of non-cancelled sessions that overlap a session of a different class (schedule clash warning). */
    private static Set<Long> overlappingAcrossClasses(List<ClassSession> sessions) {
        List<ClassSession> active = sessions.stream().filter(s -> s.getSessionStatus() != ClassSession.Status.CANCELLED)
                .sorted(Comparator.comparing(ClassSession::getStartsAt)).toList();
        Set<Long> ids = new HashSet<>();
        for (int i = 0; i < active.size(); i++) {
            for (int j = i + 1; j < active.size() && active.get(j).getStartsAt().isBefore(active.get(i).getEndsAt()); j++) {
                if (!active.get(i).getClassId().equals(active.get(j).getClassId())) {
                    ids.add(active.get(i).getId());
                    ids.add(active.get(j).getId());
                }
            }
        }
        return ids;
    }

    /**
     * Own attendance across current classes (or one class): totals per status, rate of present + late over all marks
     * (percent, 1 decimal) and every marked session, newest first. Excludes cancelled sessions.
     */
    @Transactional(readOnly = true)
    public StudentAttendanceResponse attendance(Long userId, Long classId) {
        Student student = requireStudent(userId);
        List<ClassEnrollment> enrollments = currentEnrollments(student.getId()).stream()
                .filter(e -> classId == null || e.getClassId().equals(classId)).toList();
        if (enrollments.isEmpty()) {
            return new StudentAttendanceResponse(0, 0, 0, 0, 0, List.of());
        }
        Map<Long, Classroom> classes = classesById(enrollments);
        List<SessionAttendance> marks = attendanceRepository.findByEnrollmentIdIn(
                enrollments.stream().map(ClassEnrollment::getId).toList());
        Map<Long, ClassSession> sessions = sessionRepository.findAllById(marks.stream().map(SessionAttendance::getSessionId)
                        .distinct().toList()).stream()
                .filter(s -> s.getDeletedAt() == null && s.getSessionStatus() != ClassSession.Status.CANCELLED)
                .collect(Collectors.toMap(ClassSession::getId, Function.identity()));
        List<StudentAttendanceRow> history = marks.stream()
                .filter(a -> sessions.containsKey(a.getSessionId()) && classes.containsKey(a.getClassId()))
                .map(a -> new StudentAttendanceRow(a.getSessionId(), a.getClassId(), classes.get(a.getClassId()).getClassName(),
                        sessions.get(a.getSessionId()).getStartsAt(), a.getAttendanceStatus(), a.getNote()))
                .sorted(Comparator.comparing(StudentAttendanceRow::startsAt).reversed()).toList();
        long present = history.stream().filter(r -> r.status() == SessionAttendance.Status.PRESENT).count();
        long late = history.stream().filter(r -> r.status() == SessionAttendance.Status.LATE).count();
        long excused = history.stream().filter(r -> r.status() == SessionAttendance.Status.ABSENT_EXCUSED).count();
        long unexcused = history.stream().filter(r -> r.status() == SessionAttendance.Status.ABSENT_UNEXCUSED).count();
        double rate = history.isEmpty() ? 0 : Math.round((present + late) * 1000.0 / history.size()) / 10.0;
        return new StudentAttendanceResponse(present, late, excused, unexcused, rate, history);
    }

    /** Own tuition totals across teachers: billed, paid, remaining, invoice counts and paid percentage. */
    @Transactional(readOnly = true)
    public StudentTuitionSummaryResponse tuitionSummary(Long userId) {
        List<InvoiceResponse> invoices = invoiceService.forStudent(requireStudent(userId).getId());
        long billed = invoices.stream().mapToLong(InvoiceResponse::totalAmount).sum();
        long paid = invoices.stream().mapToLong(InvoiceResponse::paidAmount).sum();
        long remaining = invoices.stream().mapToLong(InvoiceResponse::remainingAmount).sum();
        int paidCount = (int) invoices.stream().filter(i -> i.remainingAmount() == 0).count();
        int overdue = (int) invoices.stream().filter(InvoiceResponse::overdue).count();
        return new StudentTuitionSummaryResponse(billed, paid, remaining, invoices.size(), paidCount, overdue,
                billed == 0 ? 100 : (int) Math.round(paid * 100.0 / billed));
    }
}
