package org.example.be.service.notification;

import lombok.RequiredArgsConstructor;
import org.example.be.exception.ApiException;
import org.example.be.dto.notification.NotificationResponse;
import org.example.be.entity.notification.InAppNotification;
import org.example.be.repository.notification.InAppNotificationRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
public class NotificationService {

    private final InAppNotificationRepository notificationRepository;

    /** Creates an in-app notification; does nothing for a null recipient (students without an account). */
    @Transactional
    public void notify(Long recipientUserId, String type, String title, String body, String targetUrl) {
        if (recipientUserId == null) {
            return; // account-less students never receive notifications
        }
        InAppNotification notification = new InAppNotification();
        notification.setRecipientUserId(recipientUserId);
        notification.setNotificationType(type);
        notification.setTitle(title);
        notification.setBody(body);
        notification.setTargetUrl(targetUrl);
        notificationRepository.save(notification);
    }

    /** The user's 30 newest notifications. */
    @Transactional(readOnly = true)
    public List<NotificationResponse> latest(Long userId) {
        return notificationRepository.findByRecipientUserIdOrderByCreatedAtDesc(userId, PageRequest.of(0, 30))
                .stream().map(NotificationResponse::from).toList();
    }

    /** Number of unread notifications of the user. */
    @Transactional(readOnly = true)
    public long unreadCount(Long userId) {
        return notificationRepository.countByRecipientUserIdAndReadAtIsNull(userId);
    }

    /** Marks one of the user's notifications as read; 404 for other users' notifications. */
    @Transactional
    public void markRead(Long userId, Long notificationId) {
        InAppNotification notification = notificationRepository.findByIdAndRecipientUserId(notificationId, userId)
                .orElseThrow(() -> ApiException.notFound("thông báo"));
        if (notification.getReadAt() == null) {
            notification.setReadAt(Instant.now());
        }
    }

    /** Marks all of the user's notifications as read. */
    @Transactional
    public void markAllRead(Long userId) {
        notificationRepository.markAllRead(userId, Instant.now());
    }
}
