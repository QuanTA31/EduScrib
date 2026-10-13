package org.example.be.entity.classroom;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.Instant;
import java.time.LocalDate;

@Getter
@Setter
@Entity
@Table(schema = "classroom", name = "class_enrollments")
public class ClassEnrollment extends BaseEntity {

    public enum Status { ACTIVE, PAUSED, WITHDRAWN }

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "class_id", nullable = false)
    private Long classId;

    @Column(name = "student_id", nullable = false)
    private Long studentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "enrollment_status", nullable = false, length = 20)
    private Status enrollmentStatus = Status.ACTIVE;

    @Column(name = "enrolled_on", nullable = false)
    private LocalDate enrolledOn;

    @Column(name = "left_on")
    private LocalDate leftOn;

    @Column(columnDefinition = "text")
    private String note;

    @Column(name = "deleted_at")
    private Instant deletedAt;
}
