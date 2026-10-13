package org.example.be.service.administration;

import lombok.RequiredArgsConstructor;
import org.example.be.dto.administration.AdminDtos.FeedbackCount;
import org.example.be.dto.administration.AdminDtos.FeedbackReplyResponse;
import org.example.be.dto.administration.AdminDtos.FeedbackStatsResponse;
import org.example.be.dto.administration.AdminDtos.FeedbackResponse;
import org.example.be.dto.administration.AdminDtos.SubmitFeedbackRequest;
import org.example.be.dto.administration.AdminDtos.UpdateFeedbackRequest;
import org.example.be.entity.administration.UserFeedback;
import org.example.be.entity.administration.UserFeedbackReply;
import org.example.be.repository.administration.UserFeedbackReplyRepository;
import org.example.be.repository.administration.UserFeedbackRepository;
import org.example.be.auth.entity.User;
import org.example.be.auth.entity.UserRole;
import org.example.be.auth.repository.UserRepository;
import org.example.be.exception.ApiException;
import org.example.be.service.audit.AuditLogService;
import org.example.be.service.storage.StorageService;
import org.example.be.entity.storage.StoredFile;
import org.example.be.repository.storage.StoredFileRepository;
import org.example.be.service.notification.NotificationService;
import org.example.be.entity.user.Student;
import org.example.be.entity.user.TeacherProfile;
import org.example.be.repository.user.StudentRepository;
import org.example.be.repository.user.TeacherProfileRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class FeedbackService {

    /** Anti-spam: max feedback items per user per 24h. */
    private static final int DAILY_LIMIT = 5;
    /** Screenshots: at most 3 images of 5 MB per feedback. */
    private static final int MAX_SCREENSHOTS = 3;
    private static final long MAX_SCREENSHOT_BYTES = 5L * 1024 * 1024;
    private static final Set<String> IMAGE_TYPES = Set.of("image/png", "image/jpeg", "image/webp");

    /** A screenshot file to send back. */
    public record Screenshot(String fileName, String contentType, byte[] content) {
    }

    private final UserFeedbackRepository feedbackRepository;
    private final UserFeedbackReplyRepository replyRepository;
    private final UserRepository userRepository;
    private final TeacherProfileRepository teacherProfileRepository;
    private final StudentRepository studentRepository;
    private final NotificationService notificationService;
    private final StorageService storageService;
    private final StoredFileRepository fileRepository;
    private final JdbcClient jdbc;
    private final AuditLogService auditLogService;

    /** Saves feedback from a user with page URL and browser info; at most DAILY_LIMIT per 24 hours. */
    @Transactional
    public FeedbackResponse submit(Long userId, SubmitFeedbackRequest request, String userAgent) {
        if (feedbackRepository.countBySubmittedByUserIdAndCreatedAtAfter(userId, Instant.now().minus(1, ChronoUnit.DAYS)) >= DAILY_LIMIT) {
            throw ApiException.badRequest("Bạn đã gửi " + DAILY_LIMIT + " góp ý trong 24 giờ qua, vui lòng thử lại sau");
        }
        UserFeedback feedback = new UserFeedback();
        feedback.setSubmittedByUserId(userId);
        feedback.setFeedbackType(request.feedbackType());
        feedback.setFeedbackTitle(request.title().trim());
        feedback.setFeedbackContent(request.content().trim());
        feedback.setPageUrl(request.pageUrl());
        feedback.setBrowserInformation(userAgent != null && userAgent.length() > 500 ? userAgent.substring(0, 500) : userAgent);
        feedbackRepository.save(feedback);
        return toResponses(List.of(feedback), false).getFirst();
    }

    /** Feedback submitted by the user; the admin's internal note is never included. */
    @Transactional(readOnly = true)
    public List<FeedbackResponse> mine(Long userId) {
        return toResponses(feedbackRepository.findBySubmittedByUserIdOrderByCreatedAtDesc(userId), false);
    }

    /** Feedback for the admin, optionally filtered (status, type); merged duplicates are hidden unless asked. */
    @Transactional(readOnly = true)
    public List<FeedbackResponse> search(UserFeedback.Status status, UserFeedback.Type type, boolean includeDuplicates) {
        return toResponses(feedbackRepository.search(status, type, includeDuplicates), true);
    }

    /** Feedback for the admin, optionally filtered, without merged duplicates. */
    @Transactional(readOnly = true)
    public List<FeedbackResponse> search(UserFeedback.Status status, UserFeedback.Type type) {
        return search(status, type, false);
    }

    /**
     * Sets status and internal note; closing statuses set the resolved time and RESOLVED notifies the submitter. The
     * status is carried over to feedback merged into this one (their submitters are notified too).
     */
    @Transactional
    public FeedbackResponse update(Long adminUserId, Long feedbackId, UpdateFeedbackRequest request) {
        UserFeedback feedback = require(feedbackId);
        String oldStatus = feedback.getFeedbackStatus().name();
        boolean noteChanged = !java.util.Objects.equals(feedback.getAdminInternalNote(), request.adminNote());
        auditLogService.record(adminUserId, null, "FEEDBACK_UPDATED", "user_feedback", feedbackId,
                Map.of("status", oldStatus), Map.of("status", request.status().name(), "noteChanged", noteChanged));
        feedback.setAdminInternalNote(request.adminNote());
        applyStatus(feedback, request.status());
        for (UserFeedback duplicate : feedbackRepository.findByDuplicateOfFeedbackId(feedbackId)) {
            applyStatus(duplicate, request.status());
        }
        return toResponses(List.of(feedback), true).getFirst();
    }

    /**
     * Merges feedback into another one (same problem reported twice): it takes the original's status from now on.
     * {@code originalId} null un-merges. An item that others were merged into cannot itself be merged.
     */
    @Transactional
    public FeedbackResponse markDuplicate(Long adminUserId, Long feedbackId, Long originalId) {
        UserFeedback feedback = require(feedbackId);
        Map<String, Object> oldValues = new java.util.HashMap<>();
        oldValues.put("duplicateOf", feedback.getDuplicateOfFeedbackId());
        Map<String, Object> newValues = new java.util.HashMap<>();
        newValues.put("duplicateOf", originalId);
        if (originalId == null) {
            feedback.setDuplicateOfFeedbackId(null);
            auditLogService.record(adminUserId, null, "FEEDBACK_MERGED", "user_feedback", feedbackId, oldValues, newValues);
            return toResponses(List.of(feedback), true).getFirst();
        }
        UserFeedback original = require(originalId);
        if (original.getId().equals(feedbackId) || original.getDuplicateOfFeedbackId() != null) {
            throw ApiException.badRequest("Chọn một góp ý gốc khác (không phải góp ý đã được gộp)");
        }
        if (!feedbackRepository.findByDuplicateOfFeedbackId(feedbackId).isEmpty()) {
            throw ApiException.badRequest("Góp ý này đang có góp ý khác gộp vào, không thể gộp tiếp");
        }
        feedback.setDuplicateOfFeedbackId(originalId);
        applyStatus(feedback, original.getFeedbackStatus());
        auditLogService.record(adminUserId, null, "FEEDBACK_MERGED", "user_feedback", feedbackId, oldValues, newValues);
        return toResponses(List.of(feedback), true).getFirst();
    }

    /** Counts per type and status, per month for 6 months (by type) and the 8 pages reported most (open + closed). */
    @Transactional(readOnly = true)
    public FeedbackStatsResponse stats() {
        List<FeedbackCount> byType = counts("select feedback_type as k, count(*) as n from administration.user_feedback "
                + "where duplicate_of_feedback_id is null group by feedback_type order by n desc");
        List<FeedbackCount> byStatus = counts("select feedback_status as k, count(*) as n from administration.user_feedback "
                + "where duplicate_of_feedback_id is null group by feedback_status order by n desc");
        List<Map<String, Object>> byMonth = jdbc.sql("""
                        select to_char(m.month, 'YYYY-MM') as month,
                               count(f.id) filter (where f.feedback_type = 'BUG_REPORT') as bug_report,
                               count(f.id) filter (where f.feedback_type = 'FEATURE_REQUEST') as feature_request,
                               count(f.id) filter (where f.feedback_type = 'QUESTION') as question
                        from generate_series(date_trunc('month', now() at time zone 'Asia/Ho_Chi_Minh') - interval '5 months',
                                             date_trunc('month', now() at time zone 'Asia/Ho_Chi_Minh'), interval '1 month') as m(month)
                        left join administration.user_feedback f
                               on date_trunc('month', f.created_at at time zone 'Asia/Ho_Chi_Minh') = m.month
                              and f.duplicate_of_feedback_id is null
                        group by m.month order by m.month
                        """).query().listOfRows();
        // Group by path: drop the query string and numeric ids so /app/classes/12 and /app/classes/7 count together
        List<FeedbackCount> topPages = counts("""
                select regexp_replace(split_part(page_url, '?', 1), '/[0-9]+', '/:id', 'g') as k, count(*) as n
                from administration.user_feedback where page_url is not null and page_url <> ''
                group by 1 order by n desc limit 8
                """);
        long total = byStatus.stream().mapToLong(FeedbackCount::count).sum();
        long open = byStatus.stream().filter(c -> c.key().equals("NEW") || c.key().equals("IN_REVIEW"))
                .mapToLong(FeedbackCount::count).sum();
        return new FeedbackStatsResponse(total, open, byType, byStatus, byMonth, topPages);
    }

    /**
     * Attaches a screenshot (PNG/JPEG/WebP, ≤ 5 MB, at most 3) to the user's own feedback; 404 for someone else's.
     * Returns the stored file id.
     */
    @Transactional
    public Long attachScreenshot(Long userId, Long feedbackId, String fileName, String contentType, byte[] content) {
        UserFeedback feedback = require(feedbackId);
        if (!feedback.getSubmittedByUserId().equals(userId)) {
            throw ApiException.notFound("góp ý");
        }
        if (contentType == null || !IMAGE_TYPES.contains(contentType.toLowerCase())) {
            throw ApiException.badRequest("Ảnh chụp màn hình phải là PNG, JPG hoặc WebP");
        }
        if (content.length == 0 || content.length > MAX_SCREENSHOT_BYTES) {
            throw ApiException.badRequest("Ảnh tối đa 5 MB");
        }
        if (screenshotIds(List.of(feedbackId)).getOrDefault(feedbackId, List.of()).size() >= MAX_SCREENSHOTS) {
            throw ApiException.badRequest("Mỗi góp ý đính kèm tối đa " + MAX_SCREENSHOTS + " ảnh");
        }
        StoredFile file = storageService.store(userId, StoredFile.Purpose.FEEDBACK_SCREENSHOT,
                fileName == null || fileName.isBlank() ? "anh-chup.png" : fileName, contentType.toLowerCase(), content, null);
        jdbc.sql("insert into administration.user_feedback_attachments (feedback_id, file_id) values (?, ?)")
                .params(feedbackId, file.getId()).update();
        return file.getId();
    }

    /**
     * A screenshot of a feedback item: the submitter ({@code userId}) or the admin ({@code userId} null). 404 when the
     * file is not attached to that feedback or the feedback belongs to someone else.
     */
    @Transactional(readOnly = true)
    public Screenshot screenshot(Long userId, Long feedbackId, Long fileId) {
        UserFeedback feedback = require(feedbackId);
        if (userId != null && !feedback.getSubmittedByUserId().equals(userId)) {
            throw ApiException.notFound("góp ý");
        }
        if (!screenshotIds(List.of(feedbackId)).getOrDefault(feedbackId, List.of()).contains(fileId)) {
            throw ApiException.notFound("ảnh chụp màn hình");
        }
        StoredFile file = fileRepository.findByIdAndDeletedAtIsNull(fileId).orElseThrow(() -> ApiException.notFound("ảnh chụp màn hình"));
        return new Screenshot(file.getOriginalFileName(), file.getContentType(), storageService.read(file));
    }

    /** Sets a status: closing statuses stamp the resolved time, RESOLVED notifies the submitter. */
    private void applyStatus(UserFeedback feedback, UserFeedback.Status status) {
        boolean wasResolved = feedback.getFeedbackStatus() == UserFeedback.Status.RESOLVED;
        feedback.setFeedbackStatus(status);
        boolean closed = status == UserFeedback.Status.RESOLVED || status == UserFeedback.Status.WONT_FIX;
        feedback.setResolvedAt(closed ? (feedback.getResolvedAt() != null ? feedback.getResolvedAt() : Instant.now()) : null);
        if (status == UserFeedback.Status.RESOLVED && !wasResolved) {
            notificationService.notify(feedback.getSubmittedByUserId(), "FEEDBACK_RESOLVED",
                    "Góp ý \"" + feedback.getFeedbackTitle() + "\" đã được xử lý", null, feedbackUrl(feedback));
        }
    }

    /** Rows of a "k, n" count query. */
    private List<FeedbackCount> counts(String sql) {
        return jdbc.sql(sql).query((rs, i) -> new FeedbackCount(rs.getString("k"), rs.getLong("n"))).list();
    }

    /** feedbackId -> attached screenshot file ids (oldest first). */
    private Map<Long, List<Long>> screenshotIds(List<Long> feedbackIds) {
        if (feedbackIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<Long>> result = new java.util.HashMap<>();
        jdbc.sql("""
                        select a.feedback_id, a.file_id from administration.user_feedback_attachments a
                        join common.stored_files f on f.id = a.file_id and f.deleted_at is null
                        where a.feedback_id in (:ids) order by a.file_id
                        """).param("ids", feedbackIds)
                .query(rs -> {
                    result.computeIfAbsent(rs.getLong("feedback_id"), k -> new java.util.ArrayList<>()).add(rs.getLong("file_id"));
                });
        return result;
    }

    /** Adds an admin reply, moves NEW feedback to IN_REVIEW and notifies the submitter. */
    @Transactional
    public FeedbackResponse reply(Long adminUserId, Long feedbackId, String content) {
        UserFeedback feedback = require(feedbackId);
        UserFeedbackReply reply = new UserFeedbackReply();
        reply.setFeedbackId(feedbackId);
        reply.setAuthorUserId(adminUserId);
        reply.setReplyContent(content.trim());
        replyRepository.save(reply);
        if (feedback.getFeedbackStatus() == UserFeedback.Status.NEW) {
            feedback.setFeedbackStatus(UserFeedback.Status.IN_REVIEW);
        }
        notificationService.notify(feedback.getSubmittedByUserId(), "FEEDBACK_REPLIED",
                "Quản trị viên đã trả lời góp ý \"" + feedback.getFeedbackTitle() + "\"", content, feedbackUrl(feedback));
        auditLogService.record(adminUserId, null, "FEEDBACK_REPLIED", "user_feedback", feedbackId, null, Map.of());
        return toResponses(List.of(feedback), true).getFirst();
    }

    /** Feedback page of the submitter (/app/feedback or /learn/feedback). */
    private String feedbackUrl(UserFeedback feedback) {
        return userRepository.findById(feedback.getSubmittedByUserId())
                .map(u -> u.getRole() == UserRole.TEACHER ? "/app/feedback" : "/learn/feedback").orElse(null);
    }

    /** Loads feedback; 404 otherwise. */
    private UserFeedback require(Long id) {
        return feedbackRepository.findById(id).orElseThrow(() -> ApiException.notFound("góp ý"));
    }

    /**
     * Maps feedback to DTOs with submitter name/role and replies (marked as from admin when not written by the
     * submitter).
     *
     * @param includeAdminNote true only for admin endpoints; the internal note must not reach the submitter
     */
    private List<FeedbackResponse> toResponses(List<UserFeedback> feedbacks, boolean includeAdminNote) {
        List<Long> ids = feedbacks.stream().map(UserFeedback::getId).toList();
        Map<Long, List<UserFeedbackReply>> replies = replyRepository.findByFeedbackIdInOrderByCreatedAt(ids).stream()
                .collect(Collectors.groupingBy(UserFeedbackReply::getFeedbackId));
        Map<Long, List<Long>> screenshots = screenshotIds(ids);
        Map<Long, Long> duplicates = new java.util.HashMap<>();
        if (includeAdminNote && !ids.isEmpty()) {
            jdbc.sql("""
                            select duplicate_of_feedback_id as id, count(*) as n from administration.user_feedback
                            where duplicate_of_feedback_id in (:ids) group by duplicate_of_feedback_id
                            """).param("ids", ids)
                    .query(rs -> {
                        duplicates.put(rs.getLong("id"), rs.getLong("n"));
                    });
        }
        return feedbacks.stream().map(f -> {
            User submitter = userRepository.findById(f.getSubmittedByUserId()).orElseThrow();
            return new FeedbackResponse(f.getId(), f.getFeedbackType(), f.getFeedbackTitle(), f.getFeedbackContent(),
                    f.getPageUrl(), f.getFeedbackStatus(), nameOf(submitter), submitter.getRole(),
                    includeAdminNote ? f.getAdminInternalNote() : null,
                    f.getCreatedAt(), f.getResolvedAt(),
                    replies.getOrDefault(f.getId(), List.of()).stream()
                            .map(r -> new FeedbackReplyResponse(r.getId(), !r.getAuthorUserId().equals(f.getSubmittedByUserId()),
                                    r.getReplyContent(), r.getCreatedAt())).toList(),
                    screenshots.getOrDefault(f.getId(), List.of()), includeAdminNote ? f.getDuplicateOfFeedbackId() : null,
                    duplicates.getOrDefault(f.getId(), 0L).intValue());
        }).toList();
    }

    /** Display name of a user per role. */
    String nameOf(User user) {
        return switch (user.getRole()) {
            case TEACHER -> teacherProfileRepository.findById(user.getId()).map(TeacherProfile::getFullName).orElse(user.getEmail());
            case STUDENT -> studentRepository.findByUserId(user.getId()).map(Student::getDisplayName).orElse(user.getUsername());
            case ADMIN -> "Quản trị viên";
        };
    }
}
