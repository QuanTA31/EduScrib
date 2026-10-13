package org.example.be.auth.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.Instant;

/** One-time password a teacher issues to a username-only student. */
@Getter
@Setter
@Entity
@Table(schema = "identity", name = "student_temporary_passwords")
public class StudentTemporaryPassword extends BaseEntity {

    @Column(name = "student_user_id", nullable = false)
    private Long studentUserId;

    @Column(name = "issued_by_teacher_id", nullable = false)
    private Long issuedByTeacherId;

    @Column(name = "temporary_password_hash", nullable = false)
    private String temporaryPasswordHash;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "revoked_at")
    private Instant revokedAt;
}
