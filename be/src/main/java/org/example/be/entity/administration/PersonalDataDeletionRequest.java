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

/** A user's request to delete their account and personal data (Decree 13/2023), handled by the admin. */
@Getter
@Setter
@Entity
@Table(schema = "administration", name = "personal_data_deletion_requests")
public class PersonalDataDeletionRequest extends BaseEntity {

    public enum Status { RECEIVED, IN_PROGRESS, COMPLETED, REJECTED }

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "request_reason", columnDefinition = "text")
    private String requestReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "request_status", nullable = false, length = 20)
    private Status requestStatus = Status.RECEIVED;

    @Column(name = "processed_at")
    private Instant processedAt;

    @Column(name = "processed_by_user_id")
    private Long processedByUserId;

    /** Shown to the user (reason for a rejection, confirmation of the deletion). */
    @Column(name = "admin_note", columnDefinition = "text")
    private String adminNote;
}
