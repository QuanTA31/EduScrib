package org.example.be.repository.notification;

import org.example.be.entity.notification.InAppNotification;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface InAppNotificationRepository extends JpaRepository<InAppNotification, Long> {

    /** A user's notifications, newest first. */
    List<InAppNotification> findByRecipientUserIdOrderByCreatedAtDesc(Long recipientUserId, Pageable pageable);

    /** Counts a user's unread notifications. */
    long countByRecipientUserIdAndReadAtIsNull(Long recipientUserId);

    /** Notification by id scoped to its recipient. */
    Optional<InAppNotification> findByIdAndRecipientUserId(Long id, Long recipientUserId);

    /** Marks every unread notification of the user as read. */
    @Modifying
    @Query("update InAppNotification n set n.readAt = :now where n.recipientUserId = :userId and n.readAt is null")
    int markAllRead(Long userId, Instant now);
}
