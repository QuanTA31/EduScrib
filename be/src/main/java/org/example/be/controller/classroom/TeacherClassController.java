package org.example.be.controller.classroom;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.be.dto.classroom.ClassroomDtos.AttendanceRowResponse;
import org.example.be.dto.classroom.ClassroomDtos.CancelSessionRequest;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.dto.classroom.ClassroomDtos.ClassRequest;
import org.example.be.dto.classroom.ClassroomDtos.ClassSummaryResponse;
import org.example.be.dto.classroom.ClassroomDtos.CreateSessionRequest;
import org.example.be.dto.classroom.ClassroomDtos.JoinCodeResponse;
import org.example.be.dto.classroom.ClassroomDtos.MarkAttendanceRequest;
import org.example.be.dto.classroom.ClassroomDtos.RescheduleSessionRequest;
import org.example.be.dto.classroom.ClassroomDtos.ScheduleUpdateRequest;
import org.example.be.dto.classroom.ClassroomDtos.SessionResponse;
import org.example.be.dto.classroom.ClassroomDtos.SessionWriteResponse;
import org.example.be.dto.classroom.ClassroomDtos.StatusRequest;
import org.example.be.dto.classroom.ClassroomDtos.UpdateSessionRequest;
import org.example.be.dto.classroom.ClassroomDtos.AbsenceRequestResponse;
import org.example.be.dto.classroom.ClassroomDtos.AbsenceReviewRequest;
import org.example.be.dto.classroom.ClassroomDtos.AttendanceAlertResponse;
import org.example.be.dto.classroom.ClassroomDtos.AttendanceSummaryResponse;
import org.example.be.service.classroom.AbsenceRequestService;
import org.example.be.service.classroom.AttendanceStatsService;
import org.example.be.service.classroom.ClassroomService;
import org.example.be.service.classroom.SessionService;
import org.example.be.config.EduscribProperties;
import org.example.be.auth.security.AuthenticatedUser;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/teacher")
@RequiredArgsConstructor
public class TeacherClassController {

    private final ClassroomService classroomService;
    private final SessionService sessionService;
    private final AttendanceStatsService attendanceStatsService;
    private final AbsenceRequestService absenceRequestService;
    private final EduscribProperties properties;

    /** GET /api/v1/teacher/classes — teacher only; lists the caller's classes with schedule, fee and next session. */
    @GetMapping("/classes")
    public List<ClassSummaryResponse> classes() {
        return classroomService.listClasses(teacherId());
    }

    /** GET /api/v1/teacher/classes/{classId} — teacher only; 404 if the class belongs to another teacher. */
    @GetMapping("/classes/{classId}")
    public ClassDetailResponse classDetail(@PathVariable Long classId) {
        return classroomService.getClass(teacherId(), classId);
    }

    /**
     * POST /api/v1/teacher/classes — teacher only; creates a class with weekly slots and tuition policy, subject to the
     * plan's open-class limit.
     */
    @PostMapping("/classes")
    public ClassDetailResponse createClass(@Valid @RequestBody ClassRequest request) {
        return classroomService.createClass(teacherId(), request);
    }

    /** PUT /api/v1/teacher/classes/{classId} — teacher only; updates class info (and tuition policy when sent). */
    @PutMapping("/classes/{classId}")
    public ClassDetailResponse updateClass(@PathVariable Long classId, @Valid @RequestBody ClassRequest request) {
        return classroomService.updateClass(teacherId(), classId, request);
    }

    /** POST /api/v1/teacher/classes/{classId}/status — teacher only; pauses, resumes, ends or cancels a class. */
    @PostMapping("/classes/{classId}/status")
    public ClassDetailResponse changeStatus(@PathVariable Long classId, @Valid @RequestBody StatusRequest request) {
        return classroomService.changeStatus(teacherId(), classId, request.status());
    }

    /**
     * PUT /api/v1/teacher/classes/{classId}/schedule — teacher only; replaces the weekly schedule from a given date.
     */
    @PutMapping("/classes/{classId}/schedule")
    public ClassDetailResponse updateSchedule(@PathVariable Long classId, @Valid @RequestBody ScheduleUpdateRequest request) {
        return classroomService.updateSchedule(teacherId(), classId, request);
    }

    /**
     * POST /api/v1/teacher/classes/{classId}/join-code — teacher only; rotates the join code, or only toggles accepting
     * join requests when {@code accepting} is given.
     */
    @PostMapping("/classes/{classId}/join-code")
    public JoinCodeResponse joinCode(@PathVariable Long classId, @RequestParam(required = false) Boolean accepting) {
        return classroomService.rotateJoinCode(teacherId(), classId, accepting);
    }

    /** GET /api/v1/teacher/subjects — teacher only; subject names the teacher has used, for autocomplete. */
    @GetMapping("/subjects")
    public List<String> subjects() {
        return classroomService.subjects(teacherId());
    }

    /** GET /api/v1/teacher/classes/{classId}/sessions — teacher only; all sessions of one class. */
    @GetMapping("/classes/{classId}/sessions")
    public List<SessionResponse> classSessions(@PathVariable Long classId) {
        return sessionService.classSessions(teacherId(), classId);
    }

    /**
     * POST /api/v1/teacher/classes/{classId}/sessions — teacher only; adds an extra or makeup session and reports
     * schedule conflicts.
     */
    @PostMapping("/classes/{classId}/sessions")
    public SessionWriteResponse createSession(@PathVariable Long classId, @Valid @RequestBody CreateSessionRequest request) {
        return sessionService.createSession(teacherId(), classId, request);
    }

    /** Teacher calendar: sessions of all classes between two dates (inclusive). */
    @GetMapping("/sessions")
    public List<SessionResponse> sessions(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                          @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return sessionService.teacherSessions(teacherId(), from.atStartOfDay(properties.zoneId()).toInstant(),
                to.plusDays(1).atStartOfDay(properties.zoneId()).toInstant());
    }

    /** PUT /api/v1/teacher/sessions/{sessionId} — teacher only; edits lesson topic, note and meeting link. */
    @PutMapping("/sessions/{sessionId}")
    public SessionResponse updateSession(@PathVariable Long sessionId, @Valid @RequestBody UpdateSessionRequest request) {
        return sessionService.updateSession(teacherId(), sessionId, request);
    }

    /**
     * POST /api/v1/teacher/sessions/{sessionId}/cancel — teacher only; cancels a session that has no attendance yet.
     */
    @PostMapping("/sessions/{sessionId}/cancel")
    public SessionResponse cancelSession(@PathVariable Long sessionId, @Valid @RequestBody CancelSessionRequest request) {
        return sessionService.cancelSession(teacherId(), sessionId, request.reason());
    }

    /**
     * POST /api/v1/teacher/sessions/{sessionId}/reschedule — teacher only; moves a scheduled session without attendance
     * to another time and returns overlapping sessions as warnings; 404 if the session belongs to another teacher.
     */
    @PostMapping("/sessions/{sessionId}/reschedule")
    public SessionWriteResponse rescheduleSession(@PathVariable Long sessionId,
                                                  @Valid @RequestBody RescheduleSessionRequest request) {
        return sessionService.rescheduleSession(teacherId(), sessionId, request);
    }

    /**
     * POST /api/v1/teacher/sessions/{sessionId}/restore — teacher only; puts a cancelled session back on the schedule.
     */
    @PostMapping("/sessions/{sessionId}/restore")
    public SessionResponse restoreSession(@PathVariable Long sessionId) {
        return sessionService.restoreSession(teacherId(), sessionId);
    }

    /**
     * GET /api/v1/teacher/sessions/{sessionId}/attendance — teacher only; roster of the session with current attendance
     * marks.
     */
    @GetMapping("/sessions/{sessionId}/attendance")
    public List<AttendanceRowResponse> attendance(@PathVariable Long sessionId) {
        return sessionService.attendance(teacherId(), sessionId);
    }

    /**
     * PUT /api/v1/teacher/sessions/{sessionId}/attendance — teacher only; saves attendance marks (triggers prepaid
     * package usage via event).
     */
    @PutMapping("/sessions/{sessionId}/attendance")
    public List<AttendanceRowResponse> markAttendance(@PathVariable Long sessionId,
                                                      @Valid @RequestBody MarkAttendanceRequest request) {
        return sessionService.markAttendance(teacherId(), sessionId, request);
    }

    /**
     * GET /api/v1/teacher/attendance/summary — teacher only; attendance totals between two dates (inclusive),
     * optionally for one class (404 for another teacher's class).
     */
    @GetMapping("/attendance/summary")
    public AttendanceSummaryResponse attendanceSummary(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                       @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                                       @RequestParam(required = false) Long classId) {
        return attendanceStatsService.summary(teacherId(), from, to, classId);
    }

    /**
     * GET /api/v1/teacher/attendance/alerts — teacher only; students with more than {@code threshold} absences in the
     * month of {@code month} (default: this month, threshold 2).
     */
    @GetMapping("/attendance/alerts")
    public List<AttendanceAlertResponse> attendanceAlerts(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate month,
            @RequestParam(defaultValue = "2") int threshold) {
        return attendanceStatsService.alerts(teacherId(), month != null ? month : LocalDate.now(properties.zoneId()), threshold);
    }

    /** GET /api/v1/teacher/absence-requests — teacher only; pending absence requests (all when includeClosed). */
    @GetMapping("/absence-requests")
    public List<AbsenceRequestResponse> absenceRequests(@RequestParam(defaultValue = "false") boolean includeClosed) {
        return absenceRequestService.forTeacher(teacherId(), includeClosed);
    }

    /** POST /api/v1/teacher/absence-requests/{requestId}/review — teacher only; approves or rejects a pending request. */
    @PostMapping("/absence-requests/{requestId}/review")
    public AbsenceRequestResponse reviewAbsence(@PathVariable Long requestId, @Valid @RequestBody AbsenceReviewRequest request) {
        return absenceRequestService.review(teacherId(), requestId, request.approve(), request.note());
    }

    /** Id of the signed-in teacher. */
    private static Long teacherId() {
        return AuthenticatedUser.currentUserId();
    }
}
