package org.example.be.entity.grading;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** "Đầu điểm": weighted component of a class grade book, published per component for the whole class. */
@Getter
@Setter
@Entity
@Table(schema = "learning", name = "grade_components")
public class GradeComponent extends BaseEntity {

    /** MANUAL: scores typed by the teacher; ATTENDANCE: score computed from attendance. */
    public enum SourceType { MANUAL, ATTENDANCE }

    /** Grading period kind: none, a calendar day/week/month/quarter/year containing an anchor, or a free course range. */
    public enum PeriodType { NONE, DAY, WEEK, MONTH, QUARTER, YEAR, COURSE }

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "class_id", nullable = false)
    private Long classId;

    @Column(name = "component_name", nullable = false, length = 100)
    private String componentName;

    @Column(name = "weight_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal weightPercent;

    @Column(length = 500)
    private String description;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @Column(name = "is_published", nullable = false)
    private boolean published;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 20)
    private SourceType sourceType = SourceType.MANUAL;

    /** Ignore the lowest score when the student has at least two scores in this component. */
    @Column(name = "drop_lowest", nullable = false)
    private boolean dropLowest;

    /** Grading period ("kỳ chấm điểm"); NONE keeps both dates null. Normalized by {@code GradePeriods}. */
    @Enumerated(EnumType.STRING)
    @Column(name = "period_type", nullable = false, length = 10)
    private PeriodType periodType = PeriodType.NONE;

    /** First day of the grading period (null when NONE). */
    @Column(name = "period_start")
    private LocalDate periodStart;

    /** Last day of the grading period, inclusive (null when NONE). */
    @Column(name = "period_end")
    private LocalDate periodEnd;
}
