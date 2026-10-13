package org.example.be.controller.notification;

import lombok.RequiredArgsConstructor;
import org.example.be.auth.security.AuthenticatedUser;
import org.example.be.dto.notification.NotificationResponse;
import org.example.be.service.notification.NotificationService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/** Available to every logged-in user; always scoped to the caller. */
@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    /** GET /api/v1/notifications — signed-in user; latest 30 in-app notifications. */
    @GetMapping
    public List<NotificationResponse> latest() {
        return notificationService.latest(AuthenticatedUser.currentUserId());
    }

    /** GET /api/v1/notifications/unread-count — signed-in user; number of unread notifications. */
    @GetMapping("/unread-count")
    public Map<String, Long> unreadCount() {
        return Map.of("count", notificationService.unreadCount(AuthenticatedUser.currentUserId()));
    }

    /** POST /api/v1/notifications/{id}/read — signed-in user; marks one own notification as read. */
    @PostMapping("/{id}/read")
    public void markRead(@PathVariable Long id) {
        notificationService.markRead(AuthenticatedUser.currentUserId(), id);
    }

    /** POST /api/v1/notifications/read-all — signed-in user; marks all own notifications as read. */
    @PostMapping("/read-all")
    public void markAllRead() {
        notificationService.markAllRead(AuthenticatedUser.currentUserId());
    }
}
