package org.example.be.entity.grading;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.math.BigDecimal;
import java.time.Instant;

@Getter
@Setter
@Entity
@Table(schema = "learning", name = "grade_item_scores")
public class GradeItemScore extends BaseEntity {

    @Column(name = "class_id", nullable = false)
    private Long classId;

    @Column(name = "grade_item_id", nullable = false)
    private Long gradeItemId;

    @Column(name = "enrollment_id", nullable = false)
    private Long enrollmentId;

    /** Fixed 10-point scale. */
    @Column(nullable = false, precision = 4, scale = 2)
    private BigDecimal score;

    @Column(name = "teacher_comment", length = 500)
    private String teacherComment;

    @Column(name = "graded_by_user_id", nullable = false)
    private Long gradedByUserId;

    @Column(name = "graded_at", nullable = false)
    private Instant gradedAt;
}
