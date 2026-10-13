package org.example.be.dto.classroom;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.example.be.entity.classroom.AbsenceRequest;
import org.example.be.entity.classroom.ClassEnrollment;
import org.example.be.entity.classroom.ClassSession;
import org.example.be.entity.classroom.ClassStatus;
import org.example.be.entity.classroom.SessionAttendance;
import org.example.be.dto.finance.FinanceDtos.TuitionPolicyRequest;
import org.example.be.dto.finance.FinanceDtos.TuitionPolicyResponse;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public final class ClassroomDtos {

    /** Holder of nested DTO records; not instantiable. */
    private ClassroomDtos() {
    }

    public record WeeklySlotRequest(
            @NotNull @Min(value = 1, message = "Thứ không hợp lệ") @Max(value = 7, message = "Thứ không hợp lệ") Integer dayOfWeek,
            @NotNull(message = "Chọn giờ bắt đầu") LocalTime startTime,
            @NotNull(message = "Chọn giờ kết thúc") LocalTime endTime) {
    }

    public record WeeklySlotResponse(Long id, int dayOfWeek, LocalTime startTime, LocalTime endTime) {
    }

    public record ClassRequest(
            @NotBlank(message = "Vui lòng nhập tên lớp") @Size(max = 150) String className,
            @Size(max = 100) String subjectName,
            @Size(max = 50) String gradeLevel,
            String internalDescription,
            String publicDescription,
            @Positive(message = "Sĩ số phải lớn hơn 0") Integer capacity,
            @Size(max = 500) String defaultMeetingUrl,
            @NotNull(message = "Chọn ngày bắt đầu") LocalDate startDate,
            LocalDate endDate,
            boolean listedPublicly,
            boolean showsFeePublicly,
            boolean acceptingJoinRequests,
            /** Required when creating a class; ignored on update (use the schedule endpoint). */
            @Valid List<WeeklySlotRequest> weeklySlots,
            @Valid TuitionPolicyRequest tuitionPolicy,
            @Size(max = 200) String location) {

        /** Request without a location (kept for existing callers). */
        public ClassRequest(String className, String subjectName, String gradeLevel, String internalDescription,
                            String publicDescription, Integer capacity, String defaultMeetingUrl, LocalDate startDate,
                            LocalDate endDate, boolean listedPublicly, boolean showsFeePublicly,
                            boolean acceptingJoinRequests, List<WeeklySlotRequest> weeklySlots,
                            TuitionPolicyRequest tuitionPolicy) {
            this(className, subjectName, gradeLevel, internalDescription, publicDescription, capacity, defaultMeetingUrl,
                    startDate, endDate, listedPublicly, showsFeePublicly, acceptingJoinRequests, weeklySlots, tuitionPolicy,
                    null);
        }
    }

    public record ScheduleUpdateRequest(
            @NotNull(message = "Chọn ngày áp dụng") LocalDate effectiveFrom,
            @NotEmpty(message = "Lịch học cần ít nhất một buổi mỗi tuần") @Valid List<WeeklySlotRequest> slots) {
    }

    public record ClassSummaryResponse(Long id, String className, String subjectName, String gradeLevel,
                                       ClassStatus classStatus, LocalDate startDate, LocalDate endDate,
                                       long studentCount, Integer capacity, List<WeeklySlotResponse> weeklySlots,
                                       Instant nextSessionAt, String feeModel, Long feeAmount, String joinCode,
                                       String location, long completedSessionCount, long scheduledSessionCount,
                                       long paidStudentsThisMonth, long billedStudentsThisMonth) {
    }

    public record ClassDetailResponse(Long id, String className, String subjectName, String gradeLevel,
                                      ClassStatus classStatus, LocalDate startDate, LocalDate endDate,
                                      String internalDescription, String publicDescription, Integer capacity,
                                      String defaultMeetingUrl, boolean listedPublicly, boolean showsFeePublicly,
                                      boolean acceptingJoinRequests, String joinCode, long studentCount,
                                      List<WeeklySlotResponse> weeklySlots, TuitionPolicyResponse tuitionPolicy,
                                      String location, List<ScheduleConflictResponse> scheduleConflicts) {
    }

    /** Another class of the same teacher whose upcoming sessions overlap this class's upcoming sessions (warning only). */
    public record ScheduleConflictResponse(Long classId, String className, int sessionCount, Instant firstStartsAt) {
    }

    public record StatusRequest(@NotNull ClassStatus status) {
    }

    public record SessionResponse(Long id, Long classId, String className, ClassSession.Type sessionType,
                                  ClassSession.Status sessionStatus, Instant startsAt, Instant endsAt,
                                  String lessonTopic, String teacherNote, String meetingUrl,
                                  Long makeupForSessionId, String cancellationReason, int attendanceCount,
                                  boolean hasConflict, String location, Instant rescheduledFrom) {
    }

    /** Moves one session to another date/time within the class time zone. */
    public record RescheduleSessionRequest(
            @NotNull(message = "Chọn ngày học") LocalDate date,
            @NotNull(message = "Chọn giờ bắt đầu") LocalTime startTime,
            @NotNull(message = "Chọn giờ kết thúc") LocalTime endTime) {
    }

    public record CreateSessionRequest(
            @NotNull(message = "Chọn ngày học") LocalDate date,
            @NotNull(message = "Chọn giờ bắt đầu") LocalTime startTime,
            @NotNull(message = "Chọn giờ kết thúc") LocalTime endTime,
            @NotNull ClassSession.Type sessionType,
            Long makeupForSessionId,
            @Size(max = 300) String lessonTopic,
            @Size(max = 200) String location) {

        /** Request without a room (the class location is used). */
        public CreateSessionRequest(LocalDate date, LocalTime startTime, LocalTime endTime, ClassSession.Type sessionType,
                                    Long makeupForSessionId, String lessonTopic) {
            this(date, startTime, endTime, sessionType, makeupForSessionId, lessonTopic, null);
        }
    }

    public record UpdateSessionRequest(@Size(max = 300) String lessonTopic, String teacherNote,
                                       @Size(max = 500) String meetingUrl, @Size(max = 200) String location) {

        /** Request that leaves the room empty (the class location is used). */
        public UpdateSessionRequest(String lessonTopic, String teacherNote, String meetingUrl) {
            this(lessonTopic, teacherNote, meetingUrl, null);
        }
    }

    public record CancelSessionRequest(@Size(max = 500) String reason) {
    }

    /** Returned after creating/moving a session: the session plus any overlapping sessions (warning only). */
    public record SessionWriteResponse(SessionResponse session, List<SessionResponse> conflicts) {
    }

    public record AttendanceRowResponse(Long enrollmentId, Long studentId, String displayName, boolean hasAccount,
                                        SessionAttendance.Status status, String note, String studentCode,
                                        AbsenceRequestBrief absenceRequest, ClassEnrollment.Status enrollmentStatus) {
    }

    /** The latest absence request of a student for one session, shown next to the attendance mark. */
    public record AbsenceRequestBrief(Long id, AbsenceRequest.Status status, String reason) {
    }

    public record AttendanceItem(@NotNull Long enrollmentId, @NotNull SessionAttendance.Status status,
                                 @Size(max = 500) String note) {
    }

    public record MarkAttendanceRequest(@NotEmpty @Valid List<AttendanceItem> items) {
    }

    public record JoinCodeResponse(String joinCode, boolean acceptingJoinRequests) {
    }

    // ----- attendance statistics -----

    /** Attendance counts over a period (all classes or one class). */
    public record AttendanceSummaryResponse(LocalDate from, LocalDate to, long sessionCount, long markedCount,
                                            long present, long late, long absentExcused, long absentUnexcused,
                                            double attendanceRate) {
    }

    /** A student who missed more sessions than the threshold in the month. */
    public record AttendanceAlertResponse(Long enrollmentId, Long studentId, String studentName, String studentCode,
                                          Long classId, String className, long absences, long excusedAbsences,
                                          long lateCount, String guardianName, String guardianPhone) {
    }

    // ----- absence requests -----

    public record AbsenceRequestCreate(@NotBlank(message = "Nhập lý do xin nghỉ") @Size(max = 500) String reason) {
    }

    public record AbsenceReviewRequest(boolean approve, @Size(max = 500) String note) {
    }

    public record AbsenceRequestResponse(Long id, Long sessionId, Instant sessionStartsAt, Long classId, String className,
                                         Long enrollmentId, Long studentId, String studentName, String reason,
                                         AbsenceRequest.Status status, String reviewNote, Instant createdAt,
                                         Instant reviewedAt) {
    }
}
