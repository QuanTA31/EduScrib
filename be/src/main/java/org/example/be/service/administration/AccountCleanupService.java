package org.example.be.service.administration;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.dto.administration.AdminDtos.CleanupCandidate;
import org.example.be.dto.administration.AdminDtos.CleanupCaseResponse;
import org.example.be.dto.administration.AdminDtos.CleanupPreviewResponse;
import org.example.be.dto.administration.AdminDtos.CleanupScanResponse;
import org.example.be.entity.administration.AccountCleanupCase;
import org.example.be.repository.administration.AccountCleanupCaseRepository;
import org.example.be.auth.entity.AccountStatus;
import org.example.be.auth.entity.User;
import org.example.be.auth.entity.UserRole;
import org.example.be.auth.event.UserSignedInEvent;
import org.example.be.auth.repository.UserRepository;
import org.example.be.auth.service.AuthService;
import org.example.be.service.audit.AuditLogService;
import org.example.be.config.EduscribProperties;
import org.example.be.exception.ApiException;
import org.example.be.service.scheduling.ScheduledJobLock;
import org.example.be.service.notification.EmailService;
import org.example.be.service.notification.NotificationService;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Inactive accounts (decided 2026-09-30): no activity for 12 months → flagged and warned (email + in-app),
 * after 30 days the admin approves the soft delete, 30 days later the account is purged (anonymised).
 * Never flagged: the admin, teachers on a paid plan, students still enrolled in a class.
 * Signing in again closes the case.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountCleanupService {

    private static final Set<AccountCleanupCase.Status> OPEN = EnumSet.of(AccountCleanupCase.Status.FLAGGED,
            AccountCleanupCase.Status.WARNED, AccountCleanupCase.Status.APPROVED, AccountCleanupCase.Status.SOFT_DELETED);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final AccountCleanupCaseRepository caseRepository;
    private final UserRepository userRepository;
    private final AuthService authService;
    private final NotificationService notificationService;
    private final EmailService emailService;
    private final AuditLogService auditLogService;
    private final JdbcClient jdbc;
    private final EduscribProperties properties;
    private final ScheduledJobLock jobLock;
    private final TransactionTemplate transactions;

    /**
     * Daily job at 03:00 (Vietnam time): flags/warns inactive accounts and purges soft-deleted ones past their grace
     * period. Each step runs in its own transaction (a direct self-call would skip {@code @Transactional}).
     */
    @Scheduled(cron = "0 0 3 * * *", zone = "Asia/Ho_Chi_Minh")
    public void daily() {
        jobLock.runExclusively("account-cleanup", () -> {
            CleanupScanResponse result = transactions.execute(status -> scan());
            Integer purged = transactions.execute(status -> purgeDue());
            if (result.flagged() + result.warned() + purged > 0) {
                log.info("Account cleanup: flagged {}, warned {}, purged {}", result.flagged(), result.warned(), purged);
            }
        });
    }

    /**
     * Accounts inactive since before the threshold that are not protected (paid plan, current enrollment) and have no
     * open case yet. Parameter: the inactivity threshold.
     */
    private static final String CANDIDATES = """
            select u.id, u.role, u.email, u.username, coalesce(tp.full_name, st0.display_name) as display_name,
                   coalesce(u.last_activity_at, u.last_login_at, u.created_at) as inactive_since
            from identity.users u
            left join identity.teacher_profiles tp on tp.user_id = u.id
            left join identity.students st0 on st0.user_id = u.id
            where u.deleted_at is null and u.role in ('TEACHER', 'STUDENT')
              and coalesce(u.last_activity_at, u.last_login_at, u.created_at) < ?
              and not exists (select 1 from platform.account_cleanup_cases c
                              where c.user_id = u.id
                                and c.cleanup_status in ('FLAGGED', 'WARNED', 'APPROVED', 'SOFT_DELETED'))
              and not exists (select 1 from subscription.teacher_subscriptions s
                              join subscription.subscription_plans p on p.id = s.plan_id
                              where s.teacher_id = u.id and s.subscription_status in ('TRIAL', 'ACTIVE')
                                and not p.is_default_plan
                                and (s.current_period_end is null or s.current_period_end > now()))
              and not exists (select 1 from identity.students st
                              join classroom.class_enrollments e on e.student_id = st.id
                              where st.user_id = u.id and e.deleted_at is null
                                and e.enrollment_status in ('ACTIVE', 'PAUSED'))
            order by inactive_since
            """;

    /** Start of the inactivity window: now minus the configured number of months. */
    private Instant inactivityThreshold() {
        return ZonedDateTime.now(properties.zoneId()).minusMonths(properties.cleanup().inactiveMonths()).toInstant();
    }

    /**
     * Dry run: what the next scan would flag and warn, which warned cases the admin may approve now and which
     * soft-deleted accounts the next purge would anonymise. Changes nothing.
     */
    @Transactional(readOnly = true)
    public CleanupPreviewResponse preview() {
        List<CleanupCandidate> wouldFlag = jdbc.sql(CANDIDATES).param(Timestamp.from(inactivityThreshold()))
                .query((rs, i) -> new CleanupCandidate(rs.getLong("id"), UserRole.valueOf(rs.getString("role")),
                        rs.getString("display_name"), rs.getString("email") != null ? rs.getString("email") : rs.getString("username"),
                        rs.getTimestamp("inactive_since").toInstant()))
                .list();
        int alreadyFlagged = caseRepository.findByCleanupStatus(AccountCleanupCase.Status.FLAGGED).size();
        Instant now = Instant.now();
        List<CleanupCaseResponse> readyForApproval = caseRepository.findByCleanupStatus(AccountCleanupCase.Status.WARNED).stream()
                .filter(c -> c.getWarningSentAt() != null
                        && !now.isBefore(c.getWarningSentAt().plus(properties.cleanup().warningDays(), ChronoUnit.DAYS)))
                .map(this::toResponse).toList();
        List<CleanupCaseResponse> wouldPurge = caseRepository.findByCleanupStatus(AccountCleanupCase.Status.SOFT_DELETED).stream()
                .filter(c -> c.getPurgeAfter() != null && !c.getPurgeAfter().isAfter(now))
                .map(this::toResponse).toList();
        return new CleanupPreviewResponse(wouldFlag, wouldFlag.size() + alreadyFlagged, readyForApproval, wouldPurge);
    }

    /** Admin "Quét ngay": runs {@link #scan()} in one transaction and records {@code CLEANUP_SCAN_RUN} in the audit log. */
    @Transactional
    public CleanupScanResponse scanNow(Long adminId) {
        CleanupScanResponse result = scan();
        auditLogService.record(adminId, null, "CLEANUP_SCAN_RUN", "users", adminId, null,
                Map.of("flagged", result.flagged(), "warned", result.warned()));
        return result;
    }

    /** Flags newly inactive accounts and warns flagged ones; used by the daily job and by {@link #scanNow(Long)}. */
    @Transactional
    public CleanupScanResponse scan() {
        List<Map<String, Object>> candidates = jdbc.sql(CANDIDATES)
                .param(Timestamp.from(inactivityThreshold())).query().listOfRows();
        for (Map<String, Object> row : candidates) {
            AccountCleanupCase cleanupCase = new AccountCleanupCase();
            cleanupCase.setUserId(((Number) row.get("id")).longValue());
            cleanupCase.setInactiveSince(((Timestamp) row.get("inactive_since")).toInstant());
            caseRepository.save(cleanupCase);
        }
        int warned = 0;
        Instant deleteFrom = Instant.now().plus(properties.cleanup().warningDays(), ChronoUnit.DAYS);
        for (AccountCleanupCase cleanupCase : caseRepository.findByCleanupStatus(AccountCleanupCase.Status.FLAGGED)) {
            User user = userRepository.findById(cleanupCase.getUserId()).orElse(null);
            if (user == null) {
                continue;
            }
            String date = DAY.format(deleteFrom.atZone(properties.zoneId()));
            String body = "Tài khoản của bạn chưa được sử dụng trong " + properties.cleanup().inactiveMonths()
                    + " tháng. Nếu không đăng nhập lại, tài khoản có thể bị xoá từ ngày " + date + ".";
            notificationService.notify(user.getId(), "ACCOUNT_INACTIVE_WARNING", "Tài khoản sắp bị xoá do không hoạt động",
                    body, "/login");
            emailService.queue(user.getEmail(), user.getId(), "ACCOUNT_INACTIVE_WARNING",
                    "Tài khoản EduScrib sắp bị xoá do không hoạt động", "Bạn còn dùng EduScrib không?",
                    "Đăng nhập để giữ tài khoản", "/login", body, "Chỉ cần đăng nhập một lần, tài khoản sẽ được giữ lại.");
            cleanupCase.setCleanupStatus(AccountCleanupCase.Status.WARNED);
            cleanupCase.setWarningSentAt(Instant.now());
            warned++;
        }
        return new CleanupScanResponse(candidates.size(), warned);
    }

    /** Cleanup cases, open ones only unless {@code includeClosed}. */
    @Transactional(readOnly = true)
    public List<CleanupCaseResponse> cases(boolean includeClosed) {
        Set<AccountCleanupCase.Status> statuses = includeClosed ? EnumSet.allOf(AccountCleanupCase.Status.class) : OPEN;
        return caseRepository.findByCleanupStatusInOrderByFlaggedAtDesc(statuses).stream().map(this::toResponse).toList();
    }

    /** Admin approval: only after the warning period; soft-deletes the account (sessions revoked, email freed). */
    @Transactional
    public CleanupCaseResponse approve(Long adminId, Long caseId) {
        AccountCleanupCase cleanupCase = requireCase(caseId);
        if (cleanupCase.getCleanupStatus() != AccountCleanupCase.Status.WARNED) {
            throw ApiException.badRequest("Chỉ duyệt được tài khoản đã được cảnh báo");
        }
        Instant earliest = cleanupCase.getWarningSentAt().plus(properties.cleanup().warningDays(), ChronoUnit.DAYS);
        if (Instant.now().isBefore(earliest)) {
            throw ApiException.badRequest("Chưa hết " + properties.cleanup().warningDays() + " ngày cảnh báo (đến "
                    + DAY.format(earliest.atZone(properties.zoneId())) + ")");
        }
        User user = userRepository.findById(cleanupCase.getUserId()).orElseThrow();
        Instant now = Instant.now();
        user.setDeletedAt(now);
        user.setAccountStatus(AccountStatus.DISABLED);
        authService.revokeAllSessions(user.getId());
        cleanupCase.setCleanupStatus(AccountCleanupCase.Status.SOFT_DELETED);
        cleanupCase.setApprovedAt(now);
        cleanupCase.setApprovedByUserId(adminId);
        cleanupCase.setSoftDeletedAt(now);
        cleanupCase.setPurgeAfter(now.plus(properties.cleanup().purgeAfterDays(), ChronoUnit.DAYS));
        auditLogService.record(adminId, null, "ACCOUNT_SOFT_DELETED", "users", user.getId(), null, Map.of("caseId", caseId));
        return toResponse(cleanupCase);
    }

    /**
     * Soft-deletes an account right away on the admin's decision (personal data deletion request): same outcome as an
     * approved cleanup case — sessions revoked, restorable for the grace period, then anonymised by the purge job. An
     * open flagged/warned case of the user is reused. Never the admin.
     */
    @Transactional
    public CleanupCaseResponse softDeleteNow(Long adminId, Long userId, String reason) {
        User user = userRepository.findById(userId).filter(u -> u.getDeletedAt() == null)
                .orElseThrow(() -> ApiException.notFound("tài khoản"));
        if (user.getRole() == UserRole.ADMIN) {
            throw ApiException.forbidden();
        }
        Instant now = Instant.now();
        AccountCleanupCase cleanupCase = caseRepository.findFirstByUserIdAndCleanupStatusIn(userId,
                        EnumSet.of(AccountCleanupCase.Status.FLAGGED, AccountCleanupCase.Status.WARNED))
                .orElseGet(() -> {
                    AccountCleanupCase created = new AccountCleanupCase();
                    created.setUserId(userId);
                    created.setInactiveSince(now);
                    return created;
                });
        user.setDeletedAt(now);
        user.setAccountStatus(AccountStatus.DISABLED);
        authService.revokeAllSessions(userId);
        cleanupCase.setCleanupStatus(AccountCleanupCase.Status.SOFT_DELETED);
        cleanupCase.setApprovedAt(now);
        cleanupCase.setApprovedByUserId(adminId);
        cleanupCase.setSoftDeletedAt(now);
        cleanupCase.setPurgeAfter(now.plus(properties.cleanup().purgeAfterDays(), ChronoUnit.DAYS));
        cleanupCase.setClosingReason(reason);
        caseRepository.save(cleanupCase);
        auditLogService.record(adminId, null, "ACCOUNT_SOFT_DELETED", "users", userId, null,
                Map.of("caseId", cleanupCase.getId(), "reason", reason));
        return toResponse(cleanupCase);
    }

    /** Keeps an account that is flagged or warned (audited). */
    @Transactional
    public CleanupCaseResponse keep(Long adminId, Long caseId, String reason) {
        AccountCleanupCase cleanupCase = requireCase(caseId);
        if (cleanupCase.getCleanupStatus() != AccountCleanupCase.Status.FLAGGED
                && cleanupCase.getCleanupStatus() != AccountCleanupCase.Status.WARNED) {
            throw ApiException.badRequest("Chỉ giữ lại được tài khoản đang chờ xử lý");
        }
        cleanupCase.setCleanupStatus(AccountCleanupCase.Status.KEPT);
        cleanupCase.setClosingReason(reason == null || reason.isBlank() ? "Quản trị viên giữ lại" : reason.trim());
        auditLogService.record(adminId, null, "ACCOUNT_CLEANUP_KEPT", "account_cleanup_cases", caseId, null, Map.of());
        return toResponse(cleanupCase);
    }

    /** Undo a soft delete before the purge date. */
    @Transactional
    public CleanupCaseResponse restore(Long adminId, Long caseId) {
        AccountCleanupCase cleanupCase = requireCase(caseId);
        if (cleanupCase.getCleanupStatus() != AccountCleanupCase.Status.SOFT_DELETED) {
            throw ApiException.badRequest("Chỉ khôi phục được tài khoản đã xoá mềm");
        }
        User user = userRepository.findById(cleanupCase.getUserId()).orElseThrow();
        if (user.getEmail() != null && userRepository.existsByEmailAndDeletedAtIsNull(user.getEmail())) {
            throw ApiException.conflict("Email của tài khoản đã được người khác dùng, không thể khôi phục");
        }
        user.setDeletedAt(null);
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setLastActivityAt(Instant.now()); // not re-flagged tomorrow
        cleanupCase.setCleanupStatus(AccountCleanupCase.Status.RESTORED);
        cleanupCase.setClosingReason("Quản trị viên khôi phục");
        auditLogService.record(adminId, null, "ACCOUNT_RESTORED", "users", user.getId(), null, Map.of("caseId", caseId));
        return toResponse(cleanupCase);
    }

    /**
     * Purge = anonymise: login data and contact details are erased; business records the teachers still need
     * (attendance, invoices) keep the student's display name.
     */
    @Transactional
    public int purgeDue() {
        int purged = 0;
        for (AccountCleanupCase cleanupCase : caseRepository.findByCleanupStatus(AccountCleanupCase.Status.SOFT_DELETED)) {
            if (cleanupCase.getPurgeAfter() == null || cleanupCase.getPurgeAfter().isAfter(Instant.now())) {
                continue;
            }
            Long userId = cleanupCase.getUserId();
            jdbc.sql("delete from identity.user_external_identities where user_id = ?").param(userId).update();
            jdbc.sql("delete from identity.refresh_tokens where user_id = ?").param(userId).update();
            jdbc.sql("delete from identity.calendar_feed_tokens where user_id = ?").param(userId).update();
            jdbc.sql("""
                            update identity.users set email = 'deleted-' || id || '@deleted.invalid', username = null,
                                   password_hash = null, email_verified_at = null
                            where id = ? and role <> 'ADMIN'
                            """).param(userId).update();
            jdbc.sql("update identity.students set guardian_email = null, date_of_birth = null where user_id = ?").param(userId).update();
            jdbc.sql("""
                            update identity.teacher_profiles set full_name = 'Giáo viên đã xoá', phone_number = null,
                                   headline = null, biography = null, is_profile_public = false
                            where user_id = ?
                            """).param(userId).update();
            cleanupCase.setCleanupStatus(AccountCleanupCase.Status.PURGED);
            cleanupCase.setPurgedAt(Instant.now());
            auditLogService.record(null, null, "ACCOUNT_PURGED", "users", userId, null, Map.of("caseId", cleanupCase.getId()));
            purged++;
        }
        return purged;
    }

    /** Closes a flagged or warned case when its user signs in again. */
    @EventListener
    public void onSignIn(UserSignedInEvent event) {
        caseRepository.findFirstByUserIdAndCleanupStatusIn(event.userId(),
                        EnumSet.of(AccountCleanupCase.Status.FLAGGED, AccountCleanupCase.Status.WARNED))
                .ifPresent(c -> {
                    c.setCleanupStatus(AccountCleanupCase.Status.KEPT);
                    c.setClosingReason("Người dùng đăng nhập lại");
                });
    }

    /** Loads a cleanup case; 404 otherwise. */
    private AccountCleanupCase requireCase(Long caseId) {
        return caseRepository.findById(caseId).orElseThrow(() -> ApiException.notFound("hồ sơ dọn tài khoản"));
    }

    /** Case DTO with the user's role, name, email/username and the date approval becomes possible. */
    private CleanupCaseResponse toResponse(AccountCleanupCase c) {
        Map<String, Object> user = jdbc.sql("""
                        select u.role, u.email, u.username,
                               coalesce(tp.full_name, st.display_name) as display_name
                        from identity.users u
                        left join identity.teacher_profiles tp on tp.user_id = u.id
                        left join identity.students st on st.user_id = u.id
                        where u.id = ?
                        """).param(c.getUserId()).query().singleRow();
        Instant approvableFrom = c.getWarningSentAt() == null ? null
                : c.getWarningSentAt().plus(properties.cleanup().warningDays(), ChronoUnit.DAYS);
        return new CleanupCaseResponse(c.getId(), c.getUserId(), UserRole.valueOf((String) user.get("role")),
                (String) user.get("display_name"), (String) user.get("email"), (String) user.get("username"),
                c.getCleanupStatus(), c.getInactiveSince(), c.getFlaggedAt(), c.getWarningSentAt(), approvableFrom,
                c.getSoftDeletedAt(), c.getPurgeAfter(), c.getClosingReason());
    }
}
