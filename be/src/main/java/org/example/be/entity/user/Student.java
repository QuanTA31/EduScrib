package org.example.be.entity.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.Instant;
import java.time.LocalDate;

/** Global student profile: has an account (userId) or was created by a teacher without one. */
@Getter
@Setter
@Entity
@Table(schema = "identity", name = "students")
public class Student extends BaseEntity {

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    @Column(name = "guardian_email", length = 254)
    private String guardianEmail;

    @Column(name = "created_by_teacher_id")
    private Long createdByTeacherId;

    @Column(name = "claimed_at")
    private Instant claimedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    /** Whether the student profile is linked to a login account (false for teacher-managed profiles). */
    public boolean hasAccount() {
        return userId != null;
    }
}
