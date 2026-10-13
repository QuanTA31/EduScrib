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

/** One filled report; the output file is temporary (deleted after its expiry). */
@Getter
@Setter
@Entity
@Table(schema = "reporting", name = "report_exports")
public class ReportExport extends BaseEntity {

    public enum Status { PENDING, RUNNING, SUCCEEDED, FAILED }

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "template_id", nullable = false)
    private Long templateId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "export_parameters", nullable = false, columnDefinition = "jsonb")
    private String exportParameters;

    @Enumerated(EnumType.STRING)
    @Column(name = "export_status", nullable = false, length = 20)
    private Status exportStatus = Status.PENDING;

    @Column(name = "output_file_id")
    private Long outputFileId;

    @Column(name = "error_message", length = 1000)
    private String errorMessage;

    @Column(name = "requested_at", nullable = false)
    private Instant requestedAt = Instant.now();

    @Column(name = "completed_at")
    private Instant completedAt;
}
