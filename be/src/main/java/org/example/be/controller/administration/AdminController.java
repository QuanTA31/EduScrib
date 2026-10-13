package org.example.be.controller.administration;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.be.dto.administration.AdminDtos.AdminOverviewResponse;
import org.example.be.dto.administration.AdminDtos.AdminUserDetailResponse;
import org.example.be.dto.administration.AdminDtos.AdminUserResponse;
import org.example.be.dto.administration.AdminDtos.CleanupCaseResponse;
import org.example.be.dto.administration.AdminDtos.CleanupPreviewResponse;
import org.example.be.dto.administration.AdminDtos.CleanupScanResponse;
import org.example.be.dto.administration.AdminDtos.DeletionDecisionRequest;
import org.example.be.dto.administration.AdminDtos.DeletionRequestResponse;
import org.example.be.service.administration.DataDeletionRequestService;
import org.example.be.dto.administration.AdminDtos.KeepAccountRequest;
import org.example.be.dto.administration.AdminDtos.FeedbackResponse;
import org.example.be.dto.administration.AdminDtos.FeedbackStatsResponse;
import org.example.be.service.administration.FeedbackService.Screenshot;
import org.springframework.http.MediaType;
import org.example.be.dto.administration.AdminDtos.ReplyRequest;
import org.example.be.dto.administration.AdminDtos.SystemStatsResponse;
import org.example.be.dto.administration.AdminDtos.UpdateFeedbackRequest;
import org.example.be.entity.administration.UserFeedback;
import org.example.be.service.administration.AccountCleanupService;
import org.example.be.service.administration.AdminService;
import org.example.be.service.administration.FeedbackService;
import org.example.be.auth.entity.UserRole;
import org.example.be.auth.entity.AccountStatus;
import org.example.be.dto.PageResponse;
import org.example.be.dto.audit.AuditDtos.AdminAuditLogResponse;
import org.example.be.util.Downloads;
import org.springframework.http.ResponseEntity;
import org.example.be.auth.security.AuthenticatedUser;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;
    private final FeedbackService feedbackService;
    private final AccountCleanupService cleanupService;
    private final DataDeletionRequestService deletionService;

    /**
     * GET /api/v1/admin/overview — admin only; system totals, subscribers per plan and sign-ups of the last 30 days.
     */
    @GetMapping("/overview")
    public AdminOverviewResponse overview() {
        return adminService.overview();
    }

    /** GET /api/v1/admin/users — admin only; paged teacher/student accounts filtered by role and keyword. */
    @GetMapping("/users")
    public PageResponse<AdminUserResponse> users(@RequestParam(required = false) UserRole role,
                                                 @RequestParam(required = false) AccountStatus status,
                                                 @RequestParam(required = false) String plan,
                                                 @RequestParam(required = false) String keyword,
                                                 @RequestParam(defaultValue = "0") int page,
                                                 @RequestParam(defaultValue = "20") int size) {
        return adminService.users(role, status, plan, keyword, page, size);
    }

    /** GET /api/v1/admin/users/export — admin only; accounts matching the filters as Excel. */
    @GetMapping("/users/export")
    public ResponseEntity<byte[]> exportUsers(@RequestParam(required = false) UserRole role,
                                              @RequestParam(required = false) AccountStatus status,
                                              @RequestParam(required = false) String plan,
                                              @RequestParam(required = false) String keyword) {
        return Downloads.attachment(adminService.exportUsers(AuthenticatedUser.currentUserId(), role, status, plan, keyword), Downloads.XLSX, "nguoi-dung.xlsx");
    }

    /** POST /api/v1/admin/users/{userId}/lock — admin only; locks or unlocks an account (never the admin). */
    @PostMapping("/users/{userId}/lock")
    public void lock(@PathVariable Long userId, @RequestParam boolean locked) {
        adminService.setLocked(AuthenticatedUser.currentUserId(), userId, locked);
    }

    /** GET /api/v1/admin/users/{userId} — admin only; login methods, sessions, plan and usage counters of one account. */
    @GetMapping("/users/{userId}")
    public AdminUserDetailResponse userDetail(@PathVariable Long userId) {
        return adminService.userDetail(userId);
    }

    /** POST /api/v1/admin/users/{userId}/force-password-change — admin only; next sign-in must set a new password. */
    @PostMapping("/users/{userId}/force-password-change")
    public void forcePasswordChange(@PathVariable Long userId) {
        adminService.forcePasswordChange(AuthenticatedUser.currentUserId(), userId);
    }

    /** POST /api/v1/admin/users/{userId}/revoke-sessions — admin only; signs the account out everywhere (not locked). */
    @PostMapping("/users/{userId}/revoke-sessions")
    public int revokeSessions(@PathVariable Long userId) {
        return adminService.revokeSessions(AuthenticatedUser.currentUserId(), userId);
    }

    /** DELETE /api/v1/admin/users/{userId}/google — admin only; removes the Google sign-in link of an account. */
    @DeleteMapping("/users/{userId}/google")
    public void unlinkGoogle(@PathVariable Long userId) {
        adminService.unlinkGoogle(AuthenticatedUser.currentUserId(), userId);
    }

    /** GET /api/v1/admin/system-stats — admin only; storage per file type, emails of 30 days, active accounts. */
    @GetMapping("/system-stats")
    public SystemStatsResponse systemStats() {
        return adminService.systemStats();
    }

    /** GET /api/v1/admin/audit-logs — admin only; the admin's own actions and system jobs (append-only). */
    @GetMapping("/audit-logs")
    public PageResponse<AdminAuditLogResponse> auditLogs(@RequestParam(required = false) String action,
                                                         @RequestParam(defaultValue = "0") int page,
                                                         @RequestParam(defaultValue = "30") int size) {
        return adminService.auditLogs(action, page, size);
    }

    /**
     * GET /api/v1/admin/feedback — admin only; feedback filtered by status and type; merged duplicates only with
     * includeDuplicates=true.
     */
    @GetMapping("/feedback")
    public List<FeedbackResponse> feedback(@RequestParam(required = false) UserFeedback.Status status,
                                           @RequestParam(required = false) UserFeedback.Type type,
                                           @RequestParam(defaultValue = "false") boolean includeDuplicates) {
        return feedbackService.search(status, type, includeDuplicates);
    }

    /** GET /api/v1/admin/feedback/stats — admin only; counts per type, status, month and most reported pages. */
    @GetMapping("/feedback/stats")
    public FeedbackStatsResponse feedbackStats() {
        return feedbackService.stats();
    }

    /**
     * POST /api/v1/admin/feedback/{feedbackId}/duplicate-of — admin only; merges the feedback into originalId (it then
     * follows the original's status); without originalId it is un-merged.
     */
    @PostMapping("/feedback/{feedbackId}/duplicate-of")
    public FeedbackResponse markDuplicate(@PathVariable Long feedbackId, @RequestParam(required = false) Long originalId) {
        return feedbackService.markDuplicate(AuthenticatedUser.currentUserId(), feedbackId, originalId);
    }

    /** GET /api/v1/admin/feedback/{feedbackId}/screenshots/{fileId} — admin only; a screenshot attached by the submitter. */
    @GetMapping("/feedback/{feedbackId}/screenshots/{fileId}")
    public ResponseEntity<byte[]> feedbackScreenshot(@PathVariable Long feedbackId, @PathVariable Long fileId) {
        Screenshot shot = feedbackService.screenshot(null, feedbackId, fileId);
        return Downloads.inline(shot.content(), MediaType.parseMediaType(shot.contentType()), shot.fileName());
    }

    /** PUT /api/v1/admin/feedback/{feedbackId} — admin only; changes status and internal note. */
    @PutMapping("/feedback/{feedbackId}")
    public FeedbackResponse updateFeedback(@PathVariable Long feedbackId, @Valid @RequestBody UpdateFeedbackRequest request) {
        return feedbackService.update(AuthenticatedUser.currentUserId(), feedbackId, request);
    }

    /** POST /api/v1/admin/feedback/{feedbackId}/replies — admin only; replies to the submitter. */
    @PostMapping("/feedback/{feedbackId}/replies")
    public FeedbackResponse reply(@PathVariable Long feedbackId, @Valid @RequestBody ReplyRequest request) {
        return feedbackService.reply(AuthenticatedUser.currentUserId(), feedbackId, request.content());
    }

    /** GET /api/v1/admin/cleanup-cases — admin only; inactive-account cases (open only unless includeClosed). */
    @GetMapping("/cleanup-cases")
    public List<CleanupCaseResponse> cleanupCases(@RequestParam(defaultValue = "false") boolean includeClosed) {
        return cleanupService.cases(includeClosed);
    }

    /** GET /api/v1/admin/deletion-requests — admin only; personal data deletion requests (open only by default). */
    @GetMapping("/deletion-requests")
    public List<DeletionRequestResponse> deletionRequests(@RequestParam(defaultValue = "false") boolean includeClosed) {
        return deletionService.list(includeClosed);
    }

    /** POST /api/v1/admin/deletion-requests/{requestId}/start — admin only; marks a request as being handled. */
    @PostMapping("/deletion-requests/{requestId}/start")
    public DeletionRequestResponse startDeletion(@PathVariable Long requestId) {
        return deletionService.start(AuthenticatedUser.currentUserId(), requestId);
    }

    /** POST /api/v1/admin/deletion-requests/{requestId}/reject — admin only; rejects with a reason sent to the user. */
    @PostMapping("/deletion-requests/{requestId}/reject")
    public DeletionRequestResponse rejectDeletion(@PathVariable Long requestId, @Valid @RequestBody DeletionDecisionRequest request) {
        return deletionService.reject(AuthenticatedUser.currentUserId(), requestId, request.note());
    }

    /**
     * POST /api/v1/admin/deletion-requests/{requestId}/complete — admin only; soft-deletes the account now (restorable
     * from the cleanup page until it is purged) and emails the user.
     */
    @PostMapping("/deletion-requests/{requestId}/complete")
    public DeletionRequestResponse completeDeletion(@PathVariable Long requestId, @Valid @RequestBody DeletionDecisionRequest request) {
        return deletionService.complete(AuthenticatedUser.currentUserId(), requestId, request.note());
    }

    /** GET /api/v1/admin/cleanup-cases/preview — admin only; dry run of the cleanup job, changes nothing. */
    @GetMapping("/cleanup-cases/preview")
    public CleanupPreviewResponse previewCleanup() {
        return cleanupService.preview();
    }

    /** POST /api/v1/admin/cleanup-cases/scan — admin only; flags inactive accounts and sends due warnings now. */
    @PostMapping("/cleanup-cases/scan")
    public CleanupScanResponse scanInactiveAccounts() {
        return cleanupService.scanNow(AuthenticatedUser.currentUserId());
    }

    /**
     * POST /api/v1/admin/cleanup-cases/{caseId}/approve — admin only; soft-deletes a warned account after the waiting
     * period.
     */
    @PostMapping("/cleanup-cases/{caseId}/approve")
    public CleanupCaseResponse approveCleanup(@PathVariable Long caseId) {
        return cleanupService.approve(AuthenticatedUser.currentUserId(), caseId);
    }

    /** POST /api/v1/admin/cleanup-cases/{caseId}/keep — admin only; closes a case and keeps the account. */
    @PostMapping("/cleanup-cases/{caseId}/keep")
    public CleanupCaseResponse keepAccount(@PathVariable Long caseId, @Valid @RequestBody KeepAccountRequest request) {
        return cleanupService.keep(AuthenticatedUser.currentUserId(), caseId, request.reason());
    }

    /** POST /api/v1/admin/cleanup-cases/{caseId}/restore — admin only; restores a soft-deleted account before purge. */
    @PostMapping("/cleanup-cases/{caseId}/restore")
    public CleanupCaseResponse restoreAccount(@PathVariable Long caseId) {
        return cleanupService.restore(AuthenticatedUser.currentUserId(), caseId);
    }
}
