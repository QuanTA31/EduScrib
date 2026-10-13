package org.example.be.service.administration;

import lombok.RequiredArgsConstructor;
import org.example.be.dto.administration.AdminDtos.DeletionRequestResponse;
import org.example.be.entity.administration.PersonalDataDeletionRequest;
import org.example.be.entity.administration.PersonalDataDeletionRequest.Status;
import org.example.be.repository.administration.PersonalDataDeletionRequestRepository;
import org.example.be.auth.entity.User;
import org.example.be.auth.entity.UserRole;
import org.example.be.auth.repository.UserRepository;
import org.example.be.service.audit.AuditLogService;
import org.example.be.config.EduscribProperties;
import org.example.be.exception.ApiException;
import org.example.be.service.notification.EmailService;
import org.example.be.service.notification.NotificationService;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Personal data deletion requests (Decree 13/2023): a teacher or student asks to delete their account; the admin
 * starts, rejects (with a reason) or completes the request. Completing follows the inactive-account process: the
 * account is soft-deleted now (restorable from "Dọn tài khoản" for the grace period) and anonymised by the purge job.
 */
@Service
@RequiredArgsConstructor
public class DataDeletionRequestService {

    /** Internal response deadline: days after the request was filed. */
    public static final int DEADLINE_DAYS = 20;
    /** A request is urgent when it is overdue or due within this many days. */
    public static final int URGENT_DAYS = 3;

    private static final Set<Status> OPEN = EnumSet.of(Status.RECEIVED, Status.IN_PROGRESS);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final String ADMIN_TARGET = "/admin/cleanup?tab=requests";

    private final PersonalDataDeletionRequestRepository requestRepository;
    private final UserRepository userRepository;
    private final AccountCleanupService cleanupService;
    private final NotificationService notificationService;
    private final EmailService emailService;
    private final AuditLogService auditLogService;
    private final EduscribProperties properties;
    private final JdbcClient jdbc;

    /** Files a request for the signed-in user; only one open request at a time. */
    @Transactional
    public DeletionRequestResponse submit(Long userId, String reason) {
        if (requestRepository.existsByUserIdAndRequestStatusIn(userId, OPEN)) {
            throw ApiException.conflict("Bạn đã có một yêu cầu xoá dữ liệu đang chờ xử lý");
        }
        PersonalDataDeletionRequest request = new PersonalDataDeletionRequest();
        request.setUserId(userId);
        request.setRequestReason(reason == null || reason.isBlank() ? null : reason.trim());
        request = requestRepository.save(request);
        notifyReceived(userId, request);
        return toResponse(request, false);
    }

    /**
     * Tells the admin (in-app + email, without the user's free-text reason) and acknowledges the requester in-app.
     * Skipped silently for the admin when no admin account exists.
     */
    private void notifyReceived(Long userId, PersonalDataDeletionRequest request) {
        String due = DATE.format(dueAt(request).atZone(properties.zoneId()));
        userRepository.findFirstByRoleAndDeletedAtIsNull(UserRole.ADMIN).ifPresent(admin -> {
            String who = jdbc.sql("""
                            select (case u.role when 'TEACHER' then 'Giáo viên' else 'Học viên' end) || ' ' || coalesce(tp.full_name, st.display_name, u.email, u.username)
                            from identity.users u
                            left join identity.teacher_profiles tp on tp.user_id = u.id
                            left join identity.students st on st.user_id = u.id
                            where u.id = ?
                            """).param(userId).query(String.class).optional().orElse("Người dùng");
            String body = who + " gửi yêu cầu xoá dữ liệu. Hạn xử lý: " + due + ".";
            notificationService.notify(admin.getId(), "DELETION_REQUEST_RECEIVED", "Có yêu cầu xoá dữ liệu mới", body, ADMIN_TARGET);
            emailService.queue(admin.getEmail(), admin.getId(), "DELETION_REQUEST_RECEIVED", "Yêu cầu xoá dữ liệu mới — EduScrib",
                    "Có yêu cầu xoá dữ liệu mới", "Xem yêu cầu", ADMIN_TARGET, body);
        });
        notificationService.notify(userId, "DELETION_REQUEST_RECEIVED_ACK", "Đã nhận yêu cầu xoá dữ liệu",
                "Quản trị viên sẽ phản hồi trước " + due + ".", null);
    }

    /** Internal response deadline of a request: filing time plus {@link #DEADLINE_DAYS}. */
    private static Instant dueAt(PersonalDataDeletionRequest r) {
        return r.getCreatedAt().plus(DEADLINE_DAYS, ChronoUnit.DAYS);
    }

    /** The user's own requests, newest first (without other users' data). */
    @Transactional(readOnly = true)
    public List<DeletionRequestResponse> mine(Long userId) {
        return requestRepository.findByUserIdOrderByCreatedAtDesc(userId).stream().map(r -> toResponse(r, false)).toList();
    }

    /** Withdraws the user's own request while it has not been started; 404 for someone else's request. */
    @Transactional
    public DeletionRequestResponse cancel(Long userId, Long requestId) {
        PersonalDataDeletionRequest request = requestRepository.findByIdAndUserId(requestId, userId)
                .orElseThrow(() -> ApiException.notFound("yêu cầu"));
        if (request.getRequestStatus() != Status.RECEIVED) {
            throw ApiException.badRequest("Yêu cầu đang được xử lý, không thể rút lại");
        }
        request.setRequestStatus(Status.REJECTED);
        request.setAdminNote("Bạn đã rút yêu cầu");
        request.setProcessedAt(Instant.now());
        return toResponse(request, false);
    }

    /** Requests for the admin: open ones (oldest first) unless {@code includeClosed}. */
    @Transactional(readOnly = true)
    public List<DeletionRequestResponse> list(boolean includeClosed) {
        Set<Status> statuses = includeClosed ? EnumSet.allOf(Status.class) : OPEN;
        return requestRepository.findByRequestStatusInOrderByCreatedAtAsc(statuses).stream().map(r -> toResponse(r, true)).toList();
    }

    /** Marks a received request as being handled (e.g. while the teacher exports their data). Audited. */
    @Transactional
    public DeletionRequestResponse start(Long adminId, Long requestId) {
        PersonalDataDeletionRequest request = requireOpen(requestId);
        request.setRequestStatus(Status.IN_PROGRESS);
        request.setProcessedByUserId(adminId);
        auditLogService.record(adminId, null, "DELETION_REQUEST_STARTED", "personal_data_deletion_requests", requestId, null, Map.of());
        notificationService.notify(request.getUserId(), "DELETION_REQUEST_IN_PROGRESS", "Yêu cầu xoá dữ liệu đang được xử lý",
                "Quản trị viên đã nhận yêu cầu và đang xử lý.", null);
        return toResponse(request, true);
    }

    /** Rejects an open request with a reason shown to the user (in-app + email). Audited. */
    @Transactional
    public DeletionRequestResponse reject(Long adminId, Long requestId, String note) {
        if (note == null || note.isBlank()) {
            throw ApiException.badRequest("Nhập lý do từ chối để gửi cho người dùng");
        }
        PersonalDataDeletionRequest request = requireOpen(requestId);
        request.setRequestStatus(Status.REJECTED);
        request.setAdminNote(note.trim());
        request.setProcessedAt(Instant.now());
        request.setProcessedByUserId(adminId);
        auditLogService.record(adminId, null, "DELETION_REQUEST_REJECTED", "personal_data_deletion_requests", requestId, null,
                Map.of());
        User user = userRepository.findById(request.getUserId()).orElseThrow();
        notificationService.notify(user.getId(), "DELETION_REQUEST_REJECTED", "Yêu cầu xoá dữ liệu bị từ chối", note.trim(), null);
        emailService.queue(user.getEmail(), user.getId(), "DELETION_REQUEST_REJECTED", "Yêu cầu xoá dữ liệu EduScrib",
                "Yêu cầu xoá dữ liệu của bạn chưa được thực hiện", null, null, note.trim());
        return toResponse(request, true);
    }

    /**
     * Completes an open request: emails the user, then soft-deletes the account through the cleanup process (purged
     * after the grace period). Audited.
     */
    @Transactional
    public DeletionRequestResponse complete(Long adminId, Long requestId, String note) {
        PersonalDataDeletionRequest request = requireOpen(requestId);
        User user = userRepository.findById(request.getUserId()).filter(u -> u.getDeletedAt() == null)
                .orElseThrow(() -> ApiException.badRequest("Tài khoản đã bị xoá trước đó"));
        String message = note == null || note.isBlank()
                ? "Tài khoản của bạn đã được xoá theo yêu cầu. Dữ liệu cá nhân sẽ được xoá hẳn sau "
                + properties.cleanup().purgeAfterDays() + " ngày."
                : note.trim();
        emailService.queue(user.getEmail(), user.getId(), "DELETION_REQUEST_COMPLETED", "Đã xoá tài khoản EduScrib theo yêu cầu",
                "Tài khoản của bạn đã được xoá", null, null, message);
        cleanupService.softDeleteNow(adminId, user.getId(), "Yêu cầu xoá dữ liệu cá nhân (NĐ 13/2023)");
        request.setRequestStatus(Status.COMPLETED);
        request.setAdminNote(message);
        request.setProcessedAt(Instant.now());
        request.setProcessedByUserId(adminId);
        auditLogService.record(adminId, null, "DELETION_REQUEST_COMPLETED", "personal_data_deletion_requests", requestId, null, Map.of());
        return toResponse(request, true);
    }

    /** Loads a request that is still open; 404 / 400 otherwise. */
    private PersonalDataDeletionRequest requireOpen(Long requestId) {
        PersonalDataDeletionRequest request = requestRepository.findById(requestId).orElseThrow(() -> ApiException.notFound("yêu cầu"));
        if (!OPEN.contains(request.getRequestStatus())) {
            throw ApiException.badRequest("Yêu cầu đã được xử lý");
        }
        return request;
    }

    /** DTO; the requester's role, name and login are added for the admin only. */
    private DeletionRequestResponse toResponse(PersonalDataDeletionRequest r, boolean withUser) {
        Instant due = OPEN.contains(r.getRequestStatus()) ? dueAt(r) : null;
        if (!withUser) {
            return new DeletionRequestResponse(r.getId(), r.getRequestStatus(), r.getRequestReason(), r.getAdminNote(),
                    r.getCreatedAt(), r.getProcessedAt(), null, null, null, null, due);
        }
        Map<String, Object> user = jdbc.sql("""
                        select u.role, coalesce(u.email, u.username) as login, coalesce(tp.full_name, st.display_name) as display_name
                        from identity.users u
                        left join identity.teacher_profiles tp on tp.user_id = u.id
                        left join identity.students st on st.user_id = u.id
                        where u.id = ?
                        """).param(r.getUserId()).query().singleRow();
        return new DeletionRequestResponse(r.getId(), r.getRequestStatus(), r.getRequestReason(), r.getAdminNote(),
                r.getCreatedAt(), r.getProcessedAt(), r.getUserId(), UserRole.valueOf((String) user.get("role")),
                (String) user.get("display_name"), (String) user.get("login"), due);
    }
}
