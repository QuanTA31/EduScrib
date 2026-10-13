package org.example.be.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/** TOTP secret of a user (admin only for now); enabled once the first code is confirmed. */
@Getter
@Setter
@Entity
@Table(schema = "identity", name = "user_two_factor_settings")
public class UserTwoFactorSettings {

    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "secret_encrypted", nullable = false)
    private String secretEncrypted;

    @Column(name = "enabled_at")
    private Instant enabledAt;

    @Column(name = "last_used_time_step")
    private Long lastUsedTimeStep;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Sets both timestamps when the settings are first saved. */
    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    /** Refreshes the update timestamp on every change. */
    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
