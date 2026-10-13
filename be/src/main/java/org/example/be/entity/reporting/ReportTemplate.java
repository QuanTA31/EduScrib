package org.example.be.entity.reporting;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/** Teacher-made .xlsx with {{placeholders}}; the row holding {{row.*}} is repeated for each record. */
@Getter
@Setter
@Entity
@Table(schema = "reporting", name = "report_templates")
public class ReportTemplate extends BaseEntity {

    public enum DataSource { CLASS_ROSTER, ATTENDANCE, TUITION, GRADES, TEST_RESULTS }

    public enum Validation { PENDING, VALID, INVALID }

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "template_name", nullable = false, length = 150)
    private String templateName;

    @Column(name = "template_description", length = 500)
    private String templateDescription;

    @Enumerated(EnumType.STRING)
    @Column(name = "data_source", nullable = false, length = 30)
    private DataSource dataSource;

    @Column(name = "template_file_id", nullable = false)
    private Long templateFileId;

    @Enumerated(EnumType.STRING)
    @Column(name = "validation_status", nullable = false, length = 20)
    private Validation validationStatus = Validation.PENDING;

    /** [{sheet, cell, placeholder, message}] */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "validation_errors", columnDefinition = "jsonb")
    private String validationErrors;

    @Column(name = "deleted_at")
    private Instant deletedAt;
}
