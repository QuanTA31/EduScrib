package org.example.be.dto.notification;

import org.example.be.entity.notification.InAppNotification;

import java.time.Instant;

public record NotificationResponse(Long id, String type, String title, String body, String targetUrl,
                                   boolean read, Instant createdAt) {

    /** Maps an in-app notification entity to the API DTO. */
    public static NotificationResponse from(InAppNotification n) {
        return new NotificationResponse(n.getId(), n.getNotificationType(), n.getTitle(), n.getBody(),
                n.getTargetUrl(), n.getReadAt() != null, n.getCreatedAt());
    }
}
