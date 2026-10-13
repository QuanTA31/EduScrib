package org.example.be.dto.reporting;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.example.be.entity.reporting.ReportExport;
import org.example.be.entity.reporting.ReportTemplate;
import org.example.be.service.reporting.ExcelTemplateEngine.Problem;
import org.example.be.service.reporting.ReportDataService.SourceSpec;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class ReportingDtos {

    /** Holder of nested DTO records; not instantiable. */
    private ReportingDtos() {
    }

    public record TemplateResponse(Long id, String name, String description, ReportTemplate.DataSource dataSource,
                                   String dataSourceLabel, ReportTemplate.Validation validationStatus, List<Problem> problems,
                                   String fileName, long fileSize, int placeholderCount, Instant createdAt) {
    }

    public record TemplateGuideResponse(List<SourceSpec> sources, Long maxTemplates, Long maxTemplateBytes, long usedTemplates) {
    }

    /**
     * componentIds: grade components for a GRADES report, in the order of the template columns component_1..N (at most
     * 10); null/empty = the grade book order. Ignored by other data sources.
     */
    public record ExportRequest(Long classId, Long testId, LocalDate from, LocalDate to, List<Long> componentIds) {

        /** Request without chosen grade components (kept for existing callers). */
        public ExportRequest(Long classId, Long testId, LocalDate from, LocalDate to) {
            this(classId, testId, from, to, null);
        }
    }

    public record ExportResponse(Long id, Long templateId, String templateName, ReportExport.Status status,
                                 String errorMessage, Instant requestedAt, Instant completedAt, boolean downloadable,
                                 String parametersLabel) {
    }

    // ----- monthly reports -----

    public record GenerateMonthlyRequest(@NotNull Long classId, @NotNull LocalDate month) {
    }

    public record MonthlyReportSummary(Long id, Long enrollmentId, String studentName, boolean studentHasAccount,
                                       LocalDate month, boolean published, Instant publishedAt, String teacherComment,
                                       Integer attendanceRate, BigDecimal finalScore) {
    }

    /** snapshot is the frozen JSON (attendance, grades, tests, topics, tuition). */
    public record MonthlyReportResponse(Long id, Long classId, String className, String studentName, String teacherName,
                                        LocalDate month, String teacherComment, Instant publishedAt, String snapshot,
                                        String teacherSlogan, String teacherPhone) {
    }

    public record UpdateMonthlyCommentRequest(@Size(max = 5000) String teacherComment) {
    }

    public record PublishMonthlyRequest(List<Long> reportIds) {
    }
}
