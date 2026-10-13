package org.example.be.service.classroom;

import lombok.RequiredArgsConstructor;
import org.example.be.dto.classroom.ClassroomDtos.AbsenceRequestResponse;
import org.example.be.dto.classroom.ClassroomDtos.AttendanceItem;
import org.example.be.dto.classroom.ClassroomDtos.MarkAttendanceRequest;
import org.example.be.entity.classroom.AbsenceRequest;
import org.example.be.entity.classroom.ClassEnrollment;
import org.example.be.entity.classroom.ClassSession;
import org.example.be.entity.classroom.Classroom;
import org.example.be.entity.classroom.SessionAttendance;
import org.example.be.repository.classroom.AbsenceRequestRepository;
import org.example.be.repository.classroom.ClassEnrollmentRepository;
import org.example.be.repository.classroom.ClassSessionRepository;
import org.example.be.repository.classroom.ClassroomRepository;
import org.example.be.repository.classroom.SessionAttendanceRepository;
import org.example.be.exception.ApiException;
import org.example.be.service.notification.NotificationService;
import org.example.be.entity.user.Student;
import org.example.be.repository.user.StudentRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Absence requests: a student asks to miss one upcoming session of their class; the teacher approves or rejects it.
 * Approving a session that has already started marks the student ABSENT_EXCUSED right away; for a future session the
 * approval is shown on the attendance sheet so the teacher can mark it when taking attendance.
 */
@Service
@RequiredArgsConstructor
public class AbsenceRequestService {

    private static final DateTimeFormatter DAY_TIME = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy");

    private final AbsenceRequestRepository requestRepository;
    private final ClassSessionRepository sessionRepository;
    private final ClassEnrollmentRepository enrollmentRepository;
    private final ClassroomRepository classroomRepository;
    private final SessionAttendanceRepository attendanceRepository;
    private final StudentRepository studentRepository;
    private final SessionService sessionService;
    private final NotificationService notificationService;

    // ----- student -----

    /**
     * Creates a request for a session of one of the student's current classes; the session must not be cancelled or
     * over, attendance must not be taken yet and only one pending request per session is allowed. Notifies the teacher.
     */
    @Transactional
    public AbsenceRequestResponse create(Long userId, Long sessionId, String reason) {
        Student student = requireStudent(userId);
        ClassSession session = sessionRepository.findById(sessionId).filter(s -> s.getDeletedAt() == null)
                .orElseThrow(() -> ApiException.notFound("buổi học"));
        ClassEnrollment enrollment = enrollmentRepository.findCurrent(session.getClassId(), student.getId())
                .orElseThrow(() -> ApiException.notFound("buổi học"));
        if (session.getSessionStatus() == ClassSession.Status.CANCELLED) {
            throw ApiException.badRequest("Buổi học đã huỷ");
        }
        if (!session.getEndsAt().isAfter(Instant.now())) {
            throw ApiException.badRequest("Buổi học đã kết thúc, không thể xin nghỉ");
        }
        if (attendanceRepository.findBySessionIdAndEnrollmentId(sessionId, enrollment.getId()).isPresent()) {
            throw ApiException.badRequest("Giáo viên đã điểm danh buổi này");
        }
        if (requestRepository.existsBySessionIdAndEnrollmentIdAndRequestStatus(sessionId, enrollment.getId(),
                AbsenceRequest.Status.PENDING)) {
            throw ApiException.conflict("Bạn đã gửi đơn xin nghỉ cho buổi này");
        }
        AbsenceRequest request = new AbsenceRequest();
        request.setTeacherId(session.getTeacherId());
        request.setClassId(session.getClassId());
        request.setSessionId(sessionId);
        request.setEnrollmentId(enrollment.getId());
        request.setReason(reason.trim());
        requestRepository.save(request);
        Classroom classroom = classroomRepository.findById(session.getClassId()).orElseThrow();
        notificationService.notify(session.getTeacherId(), "ABSENCE_REQUESTED",
                student.getDisplayName() + " xin nghỉ buổi " + when(session, classroom) + " – " + classroom.getClassName(),
                request.getReason(), "/app/schedule");
        return toResponses(List.of(request)).getFirst();
    }

    /** The student's own requests across all classes, newest first. */
    @Transactional(readOnly = true)
    public List<AbsenceRequestResponse> mine(Long userId) {
        Student student = requireStudent(userId);
        List<Long> enrollmentIds = enrollmentRepository.findByStudentIdAndDeletedAtIsNull(student.getId()).stream()
                .map(ClassEnrollment::getId).toList();
        if (enrollmentIds.isEmpty()) {
            return List.of();
        }
        return toResponses(requestRepository.findByEnrollmentIdInOrderByCreatedAtDesc(enrollmentIds));
    }

    /** Withdraws one of the student's pending requests; 404 for other students' requests. */
    @Transactional
    public AbsenceRequestResponse cancel(Long userId, Long requestId) {
        Student student = requireStudent(userId);
        AbsenceRequest request = requestRepository.findById(requestId)
                .filter(r -> enrollmentRepository.findById(r.getEnrollmentId())
                        .map(e -> e.getStudentId().equals(student.getId())).orElse(false))
                .orElseThrow(() -> ApiException.notFound("đơn xin nghỉ"));
        if (request.getRequestStatus() != AbsenceRequest.Status.PENDING) {
            throw ApiException.badRequest("Đơn đã được xử lý");
        }
        request.setRequestStatus(AbsenceRequest.Status.CANCELLED);
        return toResponses(List.of(request)).getFirst();
    }

    // ----- teacher -----

    /** The teacher's requests: pending ones by default, or all when {@code includeClosed}. */
    @Transactional(readOnly = true)
    public List<AbsenceRequestResponse> forTeacher(Long teacherId, boolean includeClosed) {
        Collection<AbsenceRequest.Status> statuses = includeClosed
                ? EnumSet.allOf(AbsenceRequest.Status.class) : EnumSet.of(AbsenceRequest.Status.PENDING);
        return toResponses(requestRepository.findByTeacherIdAndRequestStatusInOrderByCreatedAtDesc(teacherId, statuses));
    }

    /**
     * Approves or rejects a pending request of the teacher and notifies the student. An approved request for a session
     * that has already started is recorded as ABSENT_EXCUSED immediately.
     */
    @Transactional
    public AbsenceRequestResponse review(Long teacherId, Long requestId, boolean approve, String note) {
        AbsenceRequest request = requestRepository.findByIdAndTeacherId(requestId, teacherId)
                .orElseThrow(() -> ApiException.notFound("đơn xin nghỉ"));
        if (request.getRequestStatus() != AbsenceRequest.Status.PENDING) {
            throw ApiException.badRequest("Đơn đã được xử lý");
        }
        request.setRequestStatus(approve ? AbsenceRequest.Status.APPROVED : AbsenceRequest.Status.REJECTED);
        request.setReviewNote(note == null || note.isBlank() ? null : note.trim());
        request.setReviewedAt(Instant.now());
        request.setReviewedByUserId(teacherId);
        ClassSession session = sessionRepository.findById(request.getSessionId()).orElseThrow();
        if (approve && !session.getStartsAt().isAfter(Instant.now())
                && session.getSessionStatus() != ClassSession.Status.CANCELLED) {
            String attendanceNote = ("Xin nghỉ: " + request.getReason());
            sessionService.markAttendance(teacherId, session.getId(), new MarkAttendanceRequest(List.of(new AttendanceItem(
                    request.getEnrollmentId(), SessionAttendance.Status.ABSENT_EXCUSED,
                    attendanceNote.length() > 500 ? attendanceNote.substring(0, 500) : attendanceNote))));
        }
        ClassEnrollment enrollment = enrollmentRepository.findById(request.getEnrollmentId()).orElseThrow();
        Classroom classroom = classroomRepository.findById(request.getClassId()).orElseThrow();
        studentRepository.findById(enrollment.getStudentId()).ifPresent(student -> notificationService.notify(
                student.getUserId(), approve ? "ABSENCE_APPROVED" : "ABSENCE_REJECTED",
                (approve ? "Đơn xin nghỉ được chấp nhận: " : "Đơn xin nghỉ chưa được chấp nhận: ")
                        + when(session, classroom) + " – " + classroom.getClassName(),
                request.getReviewNote(), "/learn/schedule"));
        return toResponses(List.of(request)).getFirst();
    }

    // ----- helpers -----

    /** Student profile of the signed-in account; 404 when missing. */
    private Student requireStudent(Long userId) {
        return studentRepository.findByUserId(userId).orElseThrow(() -> ApiException.notFound("hồ sơ học viên"));
    }

    /** Session start as "HH:mm dd/MM/yyyy" in the class time zone. */
    private static String when(ClassSession session, Classroom classroom) {
        return DAY_TIME.format(session.getStartsAt().atZone(ZoneId.of(classroom.getTimezone())));
    }

    /** Maps requests to DTOs with session time, class and student names. */
    private List<AbsenceRequestResponse> toResponses(List<AbsenceRequest> requests) {
        if (requests.isEmpty()) {
            return List.of();
        }
        Map<Long, ClassSession> sessions = sessionRepository.findAllById(requests.stream().map(AbsenceRequest::getSessionId)
                .distinct().toList()).stream().collect(Collectors.toMap(ClassSession::getId, Function.identity()));
        Map<Long, String> classNames = classroomRepository.findAllById(requests.stream().map(AbsenceRequest::getClassId)
                .distinct().toList()).stream().collect(Collectors.toMap(Classroom::getId, Classroom::getClassName));
        Map<Long, ClassEnrollment> enrollments = enrollmentRepository.findByIdIn(requests.stream()
                .map(AbsenceRequest::getEnrollmentId).distinct().toList()).stream()
                .collect(Collectors.toMap(ClassEnrollment::getId, Function.identity()));
        Map<Long, String> studentNames = studentRepository.findAllById(enrollments.values().stream()
                .map(ClassEnrollment::getStudentId).distinct().toList()).stream()
                .collect(Collectors.toMap(Student::getId, Student::getDisplayName));
        return requests.stream().map(r -> {
            ClassEnrollment e = enrollments.get(r.getEnrollmentId());
            return new AbsenceRequestResponse(r.getId(), r.getSessionId(), sessions.get(r.getSessionId()).getStartsAt(),
                    r.getClassId(), classNames.get(r.getClassId()), r.getEnrollmentId(), e.getStudentId(),
                    studentNames.get(e.getStudentId()), r.getReason(), r.getRequestStatus(), r.getReviewNote(),
                    r.getCreatedAt(), r.getReviewedAt());
        }).toList();
    }
}
