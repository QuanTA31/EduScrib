package org.example.be.service.classroom;

import lombok.RequiredArgsConstructor;
import org.example.be.dto.classroom.ClassroomDtos.AbsenceRequestBrief;
import org.example.be.dto.classroom.ClassroomDtos.AttendanceItem;
import org.example.be.dto.classroom.ClassroomDtos.AttendanceRowResponse;
import org.example.be.dto.classroom.ClassroomDtos.CreateSessionRequest;
import org.example.be.dto.classroom.ClassroomDtos.MarkAttendanceRequest;
import org.example.be.dto.classroom.ClassroomDtos.RescheduleSessionRequest;
import org.example.be.dto.classroom.ClassroomDtos.SessionResponse;
import org.example.be.dto.classroom.ClassroomDtos.SessionWriteResponse;
import org.example.be.dto.classroom.ClassroomDtos.UpdateSessionRequest;
import org.example.be.entity.classroom.AbsenceRequest;
import org.example.be.entity.classroom.ClassEnrollment;
import org.example.be.entity.classroom.ClassSession;
import org.example.be.entity.classroom.ClassStatus;
import org.example.be.entity.classroom.Classroom;
import org.example.be.entity.classroom.SessionAttendance;
import org.example.be.repository.classroom.AbsenceRequestRepository;
import org.example.be.repository.classroom.ClassEnrollmentRepository;
import org.example.be.repository.classroom.ClassSessionRepository;
import org.example.be.repository.classroom.ClassroomRepository;
import org.example.be.repository.classroom.SessionAttendanceRepository;
import org.example.be.service.audit.AuditLogService;
import org.example.be.exception.ApiException;
import org.example.be.entity.user.Student;
import org.example.be.entity.user.TeacherStudent;
import org.example.be.repository.user.StudentRepository;
import org.example.be.repository.user.TeacherStudentRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class SessionService {

    private final ClassSessionRepository sessionRepository;
    private final ClassroomRepository classroomRepository;
    private final ClassEnrollmentRepository enrollmentRepository;
    private final SessionAttendanceRepository attendanceRepository;
    private final StudentRepository studentRepository;
    private final ClassroomAccess access;
    private final AuditLogService auditLogService;
    private final ApplicationEventPublisher eventPublisher;
    private final TeacherStudentRepository teacherStudentRepository;
    private final AbsenceRequestRepository absenceRequestRepository;

    /** All sessions of the teacher in [from, to), with an overlap flag (warning only). */
    @Transactional(readOnly = true)
    public List<SessionResponse> teacherSessions(Long teacherId, Instant from, Instant to) {
        return toResponses(sessionRepository.findTeacherSessionsInRange(teacherId, from, to));
    }

    /** All sessions of a class owned by the teacher. */
    @Transactional(readOnly = true)
    public List<SessionResponse> classSessions(Long teacherId, Long classId) {
        access.requireClass(teacherId, classId);
        return toResponses(sessionRepository.findByClass(classId));
    }

    /**
     * Creates an EXTRA or MAKEUP session (regular ones come from the weekly schedule) and returns overlapping sessions
     * as warnings.
     */
    @Transactional
    public SessionWriteResponse createSession(Long teacherId, Long classId, CreateSessionRequest request) {
        Classroom classroom = access.requireClass(teacherId, classId);
        if (classroom.getClassStatus() == ClassStatus.CANCELLED) {
            throw ApiException.badRequest("Lớp đã huỷ, không thể thêm buổi học");
        }
        if (!request.endTime().isAfter(request.startTime())) {
            throw ApiException.badRequest("Giờ kết thúc phải sau giờ bắt đầu");
        }
        if (request.sessionType() == ClassSession.Type.REGULAR) {
            throw ApiException.badRequest("Buổi học thường được tạo tự động theo lịch tuần");
        }
        if (request.sessionType() == ClassSession.Type.MAKEUP) {
            if (request.makeupForSessionId() == null) {
                throw ApiException.badRequest("Chọn buổi học cần dạy bù");
            }
            ClassSession original = access.requireSession(teacherId, request.makeupForSessionId());
            if (!original.getClassId().equals(classId)) {
                throw ApiException.badRequest("Buổi cần dạy bù không thuộc lớp này");
            }
        }
        ZoneId zone = ZoneId.of(classroom.getTimezone());
        ClassSession session = new ClassSession();
        session.setTeacherId(teacherId);
        session.setClassId(classId);
        session.setSessionType(request.sessionType());
        session.setMakeupForSessionId(request.sessionType() == ClassSession.Type.MAKEUP ? request.makeupForSessionId() : null);
        session.setStartsAt(request.date().atTime(request.startTime()).atZone(zone).toInstant());
        session.setEndsAt(request.date().atTime(request.endTime()).atZone(zone).toInstant());
        session.setLessonTopic(request.lessonTopic());
        session.setMeetingUrl(classroom.getDefaultMeetingUrl());
        session.setLocation(blankToNull(request.location()));
        sessionRepository.save(session);
        List<SessionResponse> conflicts = toResponses(sessionRepository.findOverlapping(
                teacherId, session.getStartsAt(), session.getEndsAt(), session.getId()));
        return new SessionWriteResponse(toResponses(List.of(session)).getFirst(), conflicts);
    }

    /**
     * Moves a scheduled session without attendance to another date/time and returns overlapping sessions as warnings.
     * A weekly-slot session remembers its original start in {@code rescheduledFrom} so the generator never recreates it;
     * moving it back to the original time clears the marker.
     */
    @Transactional
    public SessionWriteResponse rescheduleSession(Long teacherId, Long sessionId, RescheduleSessionRequest request) {
        ClassSession session = access.requireSession(teacherId, sessionId);
        if (session.getSessionStatus() == ClassSession.Status.CANCELLED) {
            throw ApiException.badRequest("Khôi phục buổi trước khi dời");
        }
        if (session.getSessionStatus() != ClassSession.Status.SCHEDULED) {
            throw ApiException.badRequest("Chỉ dời được buổi chưa diễn ra hoặc chưa huỷ");
        }
        if (attendanceRepository.existsBySessionId(sessionId)) {
            throw ApiException.badRequest("Buổi học đã điểm danh, không thể dời giờ");
        }
        Classroom classroom = access.requireClass(teacherId, session.getClassId());
        if (classroom.getClassStatus() == ClassStatus.CANCELLED) {
            throw ApiException.badRequest("Lớp đã huỷ, không thể dời buổi học");
        }
        if (!request.endTime().isAfter(request.startTime())) {
            throw ApiException.badRequest("Giờ kết thúc phải sau giờ bắt đầu");
        }
        ZoneId zone = ZoneId.of(classroom.getTimezone());
        Instant newStart = request.date().atTime(request.startTime()).atZone(zone).toInstant();
        Instant newEnd = request.date().atTime(request.endTime()).atZone(zone).toInstant();
        Instant original = session.getRescheduledFrom() != null ? session.getRescheduledFrom() : session.getStartsAt();
        session.setRescheduledFrom(newStart.equals(original) ? null : original);
        session.setStartsAt(newStart);
        session.setEndsAt(newEnd);
        sessionRepository.saveAndFlush(session);
        List<SessionResponse> conflicts = toResponses(sessionRepository.findOverlapping(teacherId, newStart, newEnd, sessionId));
        return new SessionWriteResponse(toResponses(List.of(session)).getFirst(), conflicts);
    }

    /** Updates lesson topic, teacher note and meeting link of a session. */
    @Transactional
    public SessionResponse updateSession(Long teacherId, Long sessionId, UpdateSessionRequest request) {
        ClassSession session = access.requireSession(teacherId, sessionId);
        session.setLessonTopic(request.lessonTopic());
        session.setTeacherNote(request.teacherNote());
        session.setMeetingUrl(request.meetingUrl());
        session.setLocation(blankToNull(request.location()));
        return toResponses(List.of(session)).getFirst();
    }

    /** Cancels a session; refused once attendance has been recorded. */
    @Transactional
    public SessionResponse cancelSession(Long teacherId, Long sessionId, String reason) {
        ClassSession session = access.requireSession(teacherId, sessionId);
        if (attendanceRepository.existsBySessionId(sessionId)) {
            throw ApiException.badRequest("Buổi học đã điểm danh, không thể huỷ");
        }
        session.setSessionStatus(ClassSession.Status.CANCELLED);
        session.setCancellationReason(reason);
        session.setCancelledAt(Instant.now());
        session.setCancelledByClassStatus(false);
        return toResponses(List.of(session)).getFirst();
    }

    /** Restores a cancelled session to SCHEDULED. */
    @Transactional
    public SessionResponse restoreSession(Long teacherId, Long sessionId) {
        ClassSession session = access.requireSession(teacherId, sessionId);
        session.setSessionStatus(ClassSession.Status.SCHEDULED);
        session.setCancellationReason(null);
        session.setCancelledAt(null);
        session.setCancelledByClassStatus(false);
        return toResponses(List.of(session)).getFirst();
    }

    /** Roster for a session: students enrolled on that date, with their attendance if already marked. */
    @Transactional(readOnly = true)
    public List<AttendanceRowResponse> attendance(Long teacherId, Long sessionId) {
        ClassSession session = access.requireSession(teacherId, sessionId);
        Classroom classroom = access.requireClass(teacherId, session.getClassId());
        LocalDate sessionDate = session.getStartsAt().atZone(ZoneId.of(classroom.getTimezone())).toLocalDate();
        Map<Long, SessionAttendance> marked = attendanceRepository.findBySessionId(sessionId).stream()
                .collect(Collectors.toMap(SessionAttendance::getEnrollmentId, Function.identity()));
        List<ClassEnrollment> enrollments = enrollmentRepository.findByClassIdAndDeletedAtIsNull(session.getClassId()).stream()
                .filter(e -> marked.containsKey(e.getId())
                        || (!e.getEnrolledOn().isAfter(sessionDate)
                        && (e.getLeftOn() == null || !e.getLeftOn().isBefore(sessionDate))
                        && e.getEnrollmentStatus() != ClassEnrollment.Status.WITHDRAWN))
                .toList();
        Map<Long, Student> students = studentRepository.findAllById(
                enrollments.stream().map(ClassEnrollment::getStudentId).toList()).stream()
                .collect(Collectors.toMap(Student::getId, Function.identity()));
        Map<Long, String> codes = teacherStudentRepository.findByTeacherIdOrderByCreatedAtDesc(teacherId).stream()
                .filter(r -> r.getStudentCode() != null)
                .collect(Collectors.toMap(TeacherStudent::getStudentId, TeacherStudent::getStudentCode));
        // latest request per enrollment for this session (the list is newest first)
        Map<Long, AbsenceRequest> requests = absenceRequestRepository.findByEnrollmentIdInOrderByCreatedAtDesc(
                        enrollments.stream().map(ClassEnrollment::getId).toList()).stream()
                .filter(r -> r.getSessionId().equals(sessionId))
                .collect(Collectors.toMap(AbsenceRequest::getEnrollmentId, Function.identity(), (newer, older) -> newer));
        return enrollments.stream().map(e -> {
            Student student = students.get(e.getStudentId());
            SessionAttendance a = marked.get(e.getId());
            AbsenceRequest r = requests.get(e.getId());
            return new AttendanceRowResponse(e.getId(), e.getStudentId(), student.getDisplayName(), student.hasAccount(),
                    a != null ? a.getAttendanceStatus() : null, a != null ? a.getNote() : null, codes.get(e.getStudentId()),
                    r == null ? null : new AbsenceRequestBrief(r.getId(), r.getRequestStatus(), r.getReason()),
                    e.getEnrollmentStatus());
        }).sorted(Comparator.comparing(AttendanceRowResponse::displayName)).toList();
    }

    /**
     * Creates or updates attendance marks for the session, audits status changes, marks the session COMPLETED and
     * publishes AttendanceChangedEvent (prepaid package usage).
     */
    @Transactional
    public List<AttendanceRowResponse> markAttendance(Long teacherId, Long sessionId, MarkAttendanceRequest request) {
        ClassSession session = access.requireSession(teacherId, sessionId);
        if (session.getSessionStatus() == ClassSession.Status.CANCELLED) {
            throw ApiException.badRequest("Buổi học đã huỷ, không thể điểm danh");
        }
        Instant now = Instant.now();
        for (AttendanceItem item : request.items()) {
            ClassEnrollment enrollment = access.requireEnrollment(teacherId, item.enrollmentId());
            if (!enrollment.getClassId().equals(session.getClassId())) {
                throw ApiException.badRequest("Học viên không thuộc lớp của buổi học này");
            }
            SessionAttendance attendance = attendanceRepository.findBySessionIdAndEnrollmentId(sessionId, item.enrollmentId())
                    .orElse(null);
            if (attendance == null) {
                attendance = new SessionAttendance();
                attendance.setTeacherId(teacherId);
                attendance.setClassId(session.getClassId());
                attendance.setSessionId(sessionId);
                attendance.setEnrollmentId(item.enrollmentId());
            } else if (attendance.getAttendanceStatus() != item.status()) {
                auditLogService.record(teacherId, teacherId, "ATTENDANCE_UPDATED", "session_attendances",
                        attendance.getId(), Map.of("status", attendance.getAttendanceStatus().name()),
                        Map.of("status", item.status().name()));
            }
            attendance.setAttendanceStatus(item.status());
            attendance.setNote(item.note());
            attendance.setMarkedAt(now);
            attendance.setMarkedByUserId(teacherId);
            attendanceRepository.save(attendance);
        }
        session.setSessionStatus(ClassSession.Status.COMPLETED);
        attendanceRepository.flush();
        eventPublisher.publishEvent(new AttendanceChangedEvent(
                request.items().stream().map(AttendanceItem::enrollmentId).distinct().toList()));
        return attendance(teacherId, sessionId);
    }

    /** Maps sessions to DTOs with class name, attendance count and a conflict flag. */
    private List<SessionResponse> toResponses(List<ClassSession> sessions) {
        if (sessions.isEmpty()) {
            return List.of();
        }
        Map<Long, Classroom> classes = classroomRepository.findAllById(
                        sessions.stream().map(ClassSession::getClassId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(Classroom::getId, Function.identity()));
        Map<Long, Long> attendanceCounts = attendanceRepository.findBySessionIdIn(
                        sessions.stream().map(ClassSession::getId).toList()).stream()
                .collect(Collectors.groupingBy(SessionAttendance::getSessionId, Collectors.counting()));
        Set<Long> conflicting = conflictingIds(sessions);
        List<SessionResponse> result = new ArrayList<>();
        for (ClassSession s : sessions) {
            Classroom c = classes.get(s.getClassId());
            result.add(new SessionResponse(s.getId(), s.getClassId(), c.getClassName(), s.getSessionType(),
                    s.getSessionStatus(), s.getStartsAt(), s.getEndsAt(), s.getLessonTopic(), s.getTeacherNote(),
                    s.getMeetingUrl(), s.getMakeupForSessionId(), s.getCancellationReason(),
                    attendanceCounts.getOrDefault(s.getId(), 0L).intValue(), conflicting.contains(s.getId()),
                    s.getLocation() != null ? s.getLocation() : c.getLocation(), s.getRescheduledFrom()));
        }
        return result;
    }

    /** Ids of non-cancelled sessions whose time ranges overlap another session in the list. */
    private static Set<Long> conflictingIds(List<ClassSession> sessions) {
        List<ClassSession> active = sessions.stream()
                .filter(s -> s.getSessionStatus() != ClassSession.Status.CANCELLED)
                .sorted(Comparator.comparing(ClassSession::getStartsAt)).toList();
        Set<Long> ids = new HashSet<>();
        for (int i = 0; i < active.size(); i++) {
            for (int j = i + 1; j < active.size() && active.get(j).getStartsAt().isBefore(active.get(i).getEndsAt()); j++) {
                ids.add(active.get(i).getId());
                ids.add(active.get(j).getId());
            }
        }
        return ids;
    }

    /** Trimmed value, or null when blank. */
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
