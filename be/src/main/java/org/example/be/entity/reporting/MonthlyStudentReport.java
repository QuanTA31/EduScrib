package org.example.be.entity.reporting;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.time.LocalDate;

/** Monthly report of one student in one class: a snapshot frozen when published. */
@Getter
@Setter
@Entity
@Table(schema = "reporting", name = "monthly_student_reports")
public class MonthlyStudentReport extends BaseEntity {

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "class_id", nullable = false)
    private Long classId;

    @Column(name = "enrollment_id", nullable = false)
    private Long enrollmentId;

    /** First day of the month. */
    @Column(name = "report_month", nullable = false)
    private LocalDate reportMonth;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "report_snapshot", nullable = false, columnDefinition = "jsonb")
    private String reportSnapshot;

    @Column(name = "teacher_comment", columnDefinition = "text")
    private String teacherComment;

    @Column(name = "pdf_file_id")
    private Long pdfFileId;

    @Column(name = "published_at")
    private Instant publishedAt;
}
