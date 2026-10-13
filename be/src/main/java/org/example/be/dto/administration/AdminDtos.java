package org.example.be.dto.administration;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.example.be.entity.administration.AccountCleanupCase;
import org.example.be.entity.administration.PersonalDataDeletionRequest;
import org.example.be.entity.administration.UserFeedback;
import org.example.be.auth.entity.AccountStatus;
import org.example.be.auth.entity.UserRole;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class AdminDtos {

    /** Holder of nested DTO records; not instantiable. */
    private AdminDtos() {
    }

    public record SubmitFeedbackRequest(
            @NotNull UserFeedback.Type feedbackType,
            @NotBlank(message = "Nhập tiêu đề") @Size(max = 200) String title,
            @NotBlank(message = "Nhập nội dung") @Size(max = 5000) String content,
            @Size(max = 500) String pageUrl) {
    }

    public record FeedbackReplyResponse(Long id, boolean fromAdmin, String content, Instant createdAt) {
    }

    /**
     * screenshotIds: stored files attached by the submitter; duplicateOfId: the feedback this one was merged into;
     * duplicateCount: how many feedback items were merged into this one (admin only, 0 for the submitter).
     */
    public record FeedbackResponse(Long id, UserFeedback.Type feedbackType, String title, String content, String pageUrl,
                                   UserFeedback.Status status, String submitterName, UserRole submitterRole,
                                   String adminNote, Instant createdAt, Instant resolvedAt,
                                   List<FeedbackReplyResponse> replies, List<Long> screenshotIds, Long duplicateOfId,
                                   int duplicateCount) {
    }

    /** One bucket of the feedback statistics (a type, status, month or page). */
    public record FeedbackCount(String key, long count) {
    }

    /** Feedback per type and status, per month (6 months, by type) and the pages reported most often. */
    public record FeedbackStatsResponse(long total, long open, List<FeedbackCount> byType, List<FeedbackCount> byStatus,
                                        List<Map<String, Object>> byMonth, List<FeedbackCount> topPages) {
    }

    public record UpdateFeedbackRequest(@NotNull UserFeedback.Status status, String adminNote) {
    }

    public record ReplyRequest(@NotBlank(message = "Nhập nội dung trả lời") @Size(max = 5000) String content) {
    }

    public record AdminUserResponse(Long id, UserRole role, String displayName, String email, boolean hasUsername,
                                    AccountStatus accountStatus, Instant lastLoginAt, Instant createdAt, String planCode) {
    }

    public record DailyCount(String date, long count) {
    }

    public record AdminOverviewResponse(long teacherCount, long studentCount, long classCount, long newFeedbackCount,
                                        Map<String, Long> subscribersByPlan, List<DailyCount> signupsLast30Days,
                                        List<MonthlyRevenue> revenueLast6Months, long pendingPaymentCount,
                                        long pendingPaymentAmount, long openDeletionRequestCount,
                                        long urgentDeletionRequestCount, Instant nextDeletionDueAt) {
    }

    /** Confirmed plan payments and new teacher accounts of one month (yyyy-MM). */
    public record MonthlyRevenue(String month, long revenue, long confirmedPayments, long newTeachers) {
    }

    public record CleanupScanResponse(int flagged, int warned) {
    }

    public record CleanupCaseResponse(Long id, Long userId, UserRole role, String displayName, String email,
                                      String username, AccountCleanupCase.Status status, Instant inactiveSince,
                                      Instant flaggedAt, Instant warningSentAt, Instant approvableFrom,
                                      Instant softDeletedAt, Instant purgeAfter, String closingReason) {
    }

    public record KeepAccountRequest(@Size(max = 500) String reason) {
    }

    /**
     * Account overview for the admin: login methods, sessions and usage counters only (no attendance, tuition or
     * test content).
     */
    public record AdminUserDetailResponse(Long id, UserRole role, String displayName, String email, String username,
                                          AccountStatus accountStatus, boolean mustChangePassword, boolean hasPassword,
                                          String googleEmail, Instant googleLinkedAt, int activeSessions,
                                          Instant createdAt, Instant lastLoginAt, Instant lastActivityAt,
                                          String planCode, Instant planPeriodEnd, long classCount, long studentCount,
                                          long storageBytes, long fileCount) {
    }

    /** Stored bytes and file count of one file purpose. */
    public record StorageByPurpose(String purpose, long bytes, long files) {
    }

    /** Emails created on one day (yyyy-MM-dd) by delivery outcome. */
    public record DailyEmails(String date, long sent, long failed, long queued) {
    }

    /** System usage: storage, email deliveries (30 days) and active accounts. */
    public record SystemStatsResponse(long storageBytes, long fileCount, List<StorageByPurpose> storageByPurpose,
                                      long emailsSent30Days, long emailsFailed30Days, long emailsQueued,
                                      List<DailyEmails> emailsLast30Days, long activeUsers7Days, long activeUsers30Days) {
    }

    public record DeletionRequestCreate(@Size(max = 2000) String reason) {
    }

    /** Admin decision on a deletion request; the note is shown to the user. */
    public record DeletionDecisionRequest(@Size(max = 2000) String note) {
    }

    /** A personal data deletion request; user fields are filled for the admin only. */
    public record DeletionRequestResponse(Long id, PersonalDataDeletionRequest.Status status, String reason, String adminNote,
                                          Instant createdAt, Instant processedAt, Long userId, UserRole role,
                                          String displayName, String login, Instant dueAt) {
    }

    /** An account the next scan would flag. */
    public record CleanupCandidate(Long userId, UserRole role, String displayName, String login, Instant inactiveSince) {
    }

    /** Dry run of the cleanup job: what it would flag, warn, and which cases are ready for approval or purge. */
    public record CleanupPreviewResponse(List<CleanupCandidate> wouldFlag, int wouldWarn,
                                         List<CleanupCaseResponse> readyForApproval, List<CleanupCaseResponse> wouldPurge) {
    }
}
