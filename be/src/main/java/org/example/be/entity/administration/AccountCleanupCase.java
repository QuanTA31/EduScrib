package org.example.be.entity.administration;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.Instant;

/** Inactive-account workflow: FLAGGED → WARNED → (admin) APPROVED → SOFT_DELETED → PURGED; or KEPT / RESTORED. */
@Getter
@Setter
@Entity
@Table(schema = "administration", name = "account_cleanup_cases")
public class AccountCleanupCase extends BaseEntity {

    public enum Status { FLAGGED, WARNED, APPROVED, SOFT_DELETED, PURGED, KEPT, RESTORED }

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "cleanup_status", nullable = false, length = 20)
    private Status cleanupStatus = Status.FLAGGED;

    @Column(name = "inactive_since", nullable = false)
    private Instant inactiveSince;

    @Column(name = "flagged_at", nullable = false)
    private Instant flaggedAt = Instant.now();

    @Column(name = "warning_sent_at")
    private Instant warningSentAt;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "approved_by_user_id")
    private Long approvedByUserId;

    @Column(name = "soft_deleted_at")
    private Instant softDeletedAt;

    @Column(name = "purge_after")
    private Instant purgeAfter;

    @Column(name = "purged_at")
    private Instant purgedAt;

    @Column(name = "closing_reason", length = 500)
    private String closingReason;

    /** Whether the case is still being processed (not kept, restored or purged). */
    public boolean isOpen() {
        return cleanupStatus == Status.FLAGGED || cleanupStatus == Status.WARNED
                || cleanupStatus == Status.APPROVED || cleanupStatus == Status.SOFT_DELETED;
    }
}
