package org.example.be.dto.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.example.be.entity.classroom.ClassEnrollment;
import org.example.be.entity.user.TeacherStudentStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class StudentDtos {

    /** Holder of nested DTO records; not instantiable. */
    private StudentDtos() {
    }

    public record CreateStudentRequest(
            @NotBlank(message = "Vui lòng nhập tên học viên") @Size(max = 100) String displayName,
            LocalDate dateOfBirth,
            @Email(message = "Email không hợp lệ") String guardianEmail,
            Long classId,
            boolean guardianConsentConfirmed,
            @Size(max = 2000) String privateNote,
            @Size(max = 100) String guardianName,
            @Pattern(regexp = "^$|^[0-9+ .()-]{8,20}$", message = "Số điện thoại không hợp lệ") String guardianPhone,
            /** Optional; a code like HV-0007 is generated when empty. */
            @Size(max = 30) String studentCode) {

        /** Request without guardian contact and code (kept for existing callers). */
        public CreateStudentRequest(String displayName, LocalDate dateOfBirth, String guardianEmail, Long classId,
                                    boolean guardianConsentConfirmed, String privateNote) {
            this(displayName, dateOfBirth, guardianEmail, classId, guardianConsentConfirmed, privateNote, null, null, null);
        }
    }

    public record UpdateStudentRequest(
            @Size(max = 100) String displayName,
            LocalDate dateOfBirth,
            @Email(message = "Email không hợp lệ") String guardianEmail,
            TeacherStudentStatus relationshipStatus,
            boolean guardianNotificationsEnabled,
            @Size(max = 2000) String privateNote,
            /** Null keeps the current value; an empty string clears it. */
            @Size(max = 30) String studentCode,
            @Size(max = 100) String guardianName,
            @Pattern(regexp = "^$|^[0-9+ .()-]{8,20}$", message = "Số điện thoại không hợp lệ") String guardianPhone) {

        /** Request that keeps code and guardian contact unchanged. */
        public UpdateStudentRequest(String displayName, LocalDate dateOfBirth, String guardianEmail,
                                    TeacherStudentStatus relationshipStatus, boolean guardianNotificationsEnabled,
                                    String privateNote) {
            this(displayName, dateOfBirth, guardianEmail, relationshipStatus, guardianNotificationsEnabled, privateNote,
                    null, null, null);
        }
    }

    public record StudentClassInfo(Long enrollmentId, Long classId, String className,
                                   ClassEnrollment.Status enrollmentStatus, LocalDate enrolledOn) {
    }

    /** loginMethod: NONE (managed by teacher), USERNAME, EMAIL. The username itself is never exposed. */
    public record StudentResponse(Long id, String displayName, boolean hasAccount, String loginMethod,
                                  boolean createdByMe, LocalDate dateOfBirth, String guardianEmail,
                                  TeacherStudentStatus relationshipStatus, boolean guardianNotificationsEnabled,
                                  String privateNote, Instant startedAt, List<StudentClassInfo> classes,
                                  String studentCode, String guardianName, String guardianPhone, StudentMetrics metrics) {
    }

    /**
     * Learning and tuition numbers of a student with this teacher: average of all scores (10-point scale),
     * attendance rate (present + late over all marks, percent), absences in the last 30 days and unpaid tuition.
     */
    public record StudentMetrics(BigDecimal averageScore, Double attendanceRate, long markedSessions,
                                 long absencesLast30Days, long unpaidAmount, long overdueAmount) {

        /** Metrics of a student without any data yet. */
        public static StudentMetrics empty() {
            return new StudentMetrics(null, null, 0, 0, 0, 0);
        }
    }

    /** Optional filters of the student list; null fields are ignored. */
    public record StudentFilter(Long classId, String academic, String tuition, String keyword) {

        /** No filtering. */
        public static StudentFilter none() {
            return new StudentFilter(null, null, null, null);
        }
    }

    /** Numbers on top of the student list. */
    public record StudentSummaryResponse(long activeStudents, long newThisMonth, long goodStudents, long needsSupport,
                                         long unpaidStudents, long overdueStudents, long totalUnpaid) {
    }

    public record EnrollRequest(@NotNull Long studentId, LocalDate enrolledOn) {
    }

    /** Optional body of withdraw: the day the student left (null = today). */
    public record WithdrawRequest(LocalDate leftOn) {
    }

    public record RosterEntryResponse(Long enrollmentId, Long studentId, String displayName, boolean hasAccount,
                                      ClassEnrollment.Status enrollmentStatus, LocalDate enrolledOn, LocalDate leftOn,
                                      long presentCount, long absentCount) {
    }

    public record TemporaryPasswordResponse(String temporaryPassword, Instant expiresAt) {
    }

    public record ClaimInviteResponse(String code, Instant expiresAt) {
    }

    public record JoinRequestResponse(Long id, Long classId, String className, Long studentId, String displayName,
                                      Instant requestedAt) {
    }

    public record ReviewJoinRequest(boolean approve, @Size(max = 500) String reason) {
    }
}
