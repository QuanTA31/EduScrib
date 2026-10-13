package org.example.be.entity.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.Instant;

/** A teacher can see a (global) student only through this relationship. */
@Getter
@Setter
@Entity
@Table(schema = "identity", name = "teacher_students")
public class TeacherStudent extends BaseEntity {

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "student_id", nullable = false)
    private Long studentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "relationship_status", nullable = false, length = 20)
    private TeacherStudentStatus relationshipStatus = TeacherStudentStatus.ACTIVE;

    @Column(name = "guardian_notifications_enabled", nullable = false)
    private boolean guardianNotificationsEnabled;

    @Column(name = "guardian_consent_confirmed_at")
    private Instant guardianConsentConfirmedAt;

    @Column(name = "private_note", columnDefinition = "text")
    private String privateNote;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt = Instant.now();

    @Column(name = "ended_at")
    private Instant endedAt;

    /** Code shown in the teacher's lists, e.g. HV-0001; unique per teacher. */
    @Column(name = "student_code", length = 30)
    private String studentCode;

    /** Guardian contact kept by this teacher only. */
    @Column(name = "guardian_name", length = 100)
    private String guardianName;

    @Column(name = "guardian_phone", length = 20)
    private String guardianPhone;
}
