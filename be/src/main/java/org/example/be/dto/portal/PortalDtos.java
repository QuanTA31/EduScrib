package org.example.be.dto.portal;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.example.be.dto.classroom.ClassroomDtos.WeeklySlotResponse;
import org.example.be.entity.classroom.AbsenceRequest;
import org.example.be.entity.classroom.ClassEnrollment;
import org.example.be.entity.classroom.ClassJoinRequest;
import org.example.be.entity.classroom.ClassSession;
import org.example.be.entity.classroom.SessionAttendance;

import java.time.Instant;
import java.util.List;

public final class PortalDtos {

    /** Holder of nested DTO records; not instantiable. */
    private PortalDtos() {
    }

    /** remainingSessions < 0 = sessions taught but not yet covered by a paid package. */
    public record StudentPackageResponse(Long classId, String className, String teacherName, int purchasedSessions,
                                         int usedSessions, int adjustedSessions, int remainingSessions) {
    }

    public record StudentClassResponse(Long classId, String className, String subjectName, String teacherName,
                                       ClassEnrollment.Status enrollmentStatus, List<WeeklySlotResponse> weeklySlots,
                                       String meetingUrl) {
    }

    public record StudentSessionResponse(Long id, Long classId, String className, String teacherName,
                                         ClassSession.Type sessionType, ClassSession.Status sessionStatus,
                                         Instant startsAt, Instant endsAt, String lessonTopic, String meetingUrl,
                                         SessionAttendance.Status myAttendance, boolean overlapsOtherClass,
                                         String location, String attendanceNote, AbsenceRequest.Status absenceRequestStatus,
                                         Instant rescheduledFrom) {
    }

    public record StudentOverviewResponse(String displayName, int classCount, long unpaidAmount, int unpaidInvoiceCount,
                                          int overdueInvoiceCount, long attendedSessions, long totalMarkedSessions,
                                          List<StudentSessionResponse> upcomingSessions) {
    }

    public record JoinClassRequest(@NotBlank(message = "Nhập mã lớp") @Size(max = 12) String joinCode) {
    }

    public record ClaimProfileRequest(@NotBlank(message = "Nhập mã nhận hồ sơ") @Size(max = 12) String code) {
    }

    public record MyJoinRequestResponse(Long id, String className, String teacherName,
                                        ClassJoinRequest.Status status, String rejectionReason, Instant requestedAt) {
    }

    public record ProfileResponse(String displayName, String guardianEmail, String loginMethod, String username,
                                  String email) {
    }

    public record UpdateProfileRequest(@NotBlank(message = "Nhập tên hiển thị") @Size(max = 100) String displayName,
                                       @Email(message = "Email không hợp lệ") String guardianEmail) {
    }

    /** Own attendance totals and history (all classes or one class). */
    public record StudentAttendanceResponse(long present, long late, long absentExcused, long absentUnexcused,
                                            double attendanceRate, List<StudentAttendanceRow> history) {
    }

    public record StudentAttendanceRow(Long sessionId, Long classId, String className, Instant startsAt,
                                       SessionAttendance.Status status, String note, String teacherName) {
    }

    /** Own tuition totals across all teachers. */
    public record StudentTuitionSummaryResponse(long totalBilled, long totalPaid, long totalRemaining,
                                                int invoiceCount, int paidInvoiceCount, int overdueInvoiceCount,
                                                int paidPercent) {
    }
}
