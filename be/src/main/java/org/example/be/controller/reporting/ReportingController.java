package org.example.be.controller.reporting;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.be.auth.security.AuthenticatedUser;
import org.example.be.util.Downloads;
import org.example.be.dto.reporting.ReportingDtos.ExportRequest;
import org.example.be.dto.reporting.ReportingDtos.ExportResponse;
import org.example.be.dto.reporting.ReportingDtos.GenerateMonthlyRequest;
import org.example.be.dto.reporting.ReportingDtos.MonthlyReportResponse;
import org.example.be.dto.reporting.ReportingDtos.MonthlyReportSummary;
import org.example.be.dto.reporting.ReportingDtos.PublishMonthlyRequest;
import org.example.be.dto.reporting.ReportingDtos.TemplateGuideResponse;
import org.example.be.dto.reporting.ReportingDtos.TemplateResponse;
import org.example.be.dto.reporting.ReportingDtos.UpdateMonthlyCommentRequest;
import org.example.be.entity.reporting.ReportTemplate;
import org.example.be.service.reporting.ExcelTemplateEngine;
import org.example.be.service.reporting.MonthlyReportPdfService;
import org.example.be.service.reporting.MonthlyReportService;
import org.example.be.service.reporting.ReportTemplateService;
import org.example.be.service.reporting.ReportTemplateService.FileDownload;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class ReportingController {

    private final ReportTemplateService templateService;
    private final MonthlyReportService monthlyService;
    private final MonthlyReportPdfService monthlyPdfService;

    // ----- Excel templates (Module R) -----

    /**
     * GET /api/v1/teacher/report-templates/guide — teacher only; placeholder guide for each data source and plan
     * limits.
     */
    @GetMapping("/api/v1/teacher/report-templates/guide")
    public TemplateGuideResponse guide() {
        return templateService.guide(teacherId());
    }

    /** GET /api/v1/teacher/report-templates — teacher only; the teacher's Excel templates with validation status. */
    @GetMapping("/api/v1/teacher/report-templates")
    public List<TemplateResponse> templates() {
        return templateService.templates(teacherId());
    }

    /**
     * POST /api/v1/teacher/report-templates — teacher only; uploads an .xlsx template for a data source (plan limits
     * apply).
     */
    @PostMapping(value = "/api/v1/teacher/report-templates", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public TemplateResponse upload(@RequestPart("file") MultipartFile file,
                                   @RequestParam ReportTemplate.DataSource dataSource,
                                   @RequestParam(required = false) String name,
                                   @RequestParam(required = false) String description) throws IOException {
        return templateService.upload(teacherId(), name, description, dataSource, file.getOriginalFilename(), file.getBytes());
    }

    /**
     * PUT /api/v1/teacher/report-templates/{templateId} — teacher only; renames a template or replaces its file / data
     * source.
     */
    @PutMapping(value = "/api/v1/teacher/report-templates/{templateId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public TemplateResponse update(@PathVariable Long templateId,
                                   @RequestPart(value = "file", required = false) MultipartFile file,
                                   @RequestParam(required = false) ReportTemplate.DataSource dataSource,
                                   @RequestParam(required = false) String name,
                                   @RequestParam(required = false) String description) throws IOException {
        return templateService.update(teacherId(), templateId, name, description, dataSource,
                file != null ? file.getOriginalFilename() : null, file != null ? file.getBytes() : null);
    }

    /** DELETE /api/v1/teacher/report-templates/{templateId} — teacher only; deletes a template. */
    @DeleteMapping("/api/v1/teacher/report-templates/{templateId}")
    public void delete(@PathVariable Long templateId) {
        templateService.delete(teacherId(), templateId);
    }

    /** GET /api/v1/teacher/report-templates/{templateId}/file — teacher only; downloads the uploaded template file. */
    @GetMapping("/api/v1/teacher/report-templates/{templateId}/file")
    public ResponseEntity<byte[]> templateFile(@PathVariable Long templateId) {
        return xlsx(templateService.templateFileDownload(teacherId(), templateId));
    }

    /**
     * GET /api/v1/teacher/report-templates/samples/{dataSource} — teacher only; downloads a ready-made sample template.
     */
    @GetMapping("/api/v1/teacher/report-templates/samples/{dataSource}")
    public ResponseEntity<byte[]> sample(@PathVariable ReportTemplate.DataSource dataSource) {
        return xlsx(templateService.sample(dataSource));
    }

    /**
     * POST /api/v1/teacher/report-templates/{templateId}/exports — teacher only; fills the template with data for a
     * class/test/period.
     */
    @PostMapping("/api/v1/teacher/report-templates/{templateId}/exports")
    public ExportResponse export(@PathVariable Long templateId, @RequestBody ExportRequest request) {
        return templateService.export(teacherId(), templateId, request);
    }

    /**
     * POST /api/v1/teacher/report-templates/{templateId}/preview — teacher only; the filled template as text (first 50
     * rows × 15 columns per sheet), nothing stored. 404 for another teacher's template.
     */
    @PostMapping("/api/v1/teacher/report-templates/{templateId}/preview")
    public List<ExcelTemplateEngine.SheetGrid> preview(@PathVariable Long templateId, @RequestBody ExportRequest request) {
        return templateService.preview(teacherId(), templateId, request);
    }

    /** GET /api/v1/teacher/report-exports — teacher only; recent exports (files are kept for a limited time). */
    @GetMapping("/api/v1/teacher/report-exports")
    public List<ExportResponse> exports() {
        return templateService.exports(teacherId());
    }

    /** GET /api/v1/teacher/report-exports/{exportId}/file — teacher only; downloads a generated report. */
    @GetMapping("/api/v1/teacher/report-exports/{exportId}/file")
    public ResponseEntity<byte[]> exportFile(@PathVariable Long exportId) {
        return xlsx(templateService.exportDownload(teacherId(), exportId));
    }

    // ----- monthly reports (Module 5) -----

    /** GET /api/v1/teacher/monthly-reports — teacher only; reports of a class for a month. */
    @GetMapping("/api/v1/teacher/monthly-reports")
    public List<MonthlyReportSummary> monthlyReports(@RequestParam Long classId,
                                                     @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate month) {
        return monthlyService.list(teacherId(), classId, month);
    }

    /**
     * POST /api/v1/teacher/monthly-reports/generate — teacher only; creates or refreshes draft monthly reports for a
     * class.
     */
    @PostMapping("/api/v1/teacher/monthly-reports/generate")
    public List<MonthlyReportSummary> generate(@Valid @RequestBody GenerateMonthlyRequest request) {
        return monthlyService.generate(teacherId(), request.classId(), request.month());
    }

    /** GET /api/v1/teacher/monthly-reports/{reportId} — teacher only; one monthly report with its data snapshot. */
    @GetMapping("/api/v1/teacher/monthly-reports/{reportId}")
    public MonthlyReportResponse monthlyReport(@PathVariable Long reportId) {
        return monthlyService.get(teacherId(), reportId);
    }

    /** PUT /api/v1/teacher/monthly-reports/{reportId}/comment — teacher only; saves the teacher's comment. */
    @PutMapping("/api/v1/teacher/monthly-reports/{reportId}/comment")
    public MonthlyReportResponse updateComment(@PathVariable Long reportId, @Valid @RequestBody UpdateMonthlyCommentRequest request) {
        return monthlyService.updateComment(teacherId(), reportId, request.teacherComment());
    }

    /**
     * POST /api/v1/teacher/monthly-reports/{reportId}/regenerate — teacher only; recomputes the snapshot of a draft
     * report.
     */
    @PostMapping("/api/v1/teacher/monthly-reports/{reportId}/regenerate")
    public MonthlyReportResponse regenerate(@PathVariable Long reportId) {
        return monthlyService.regenerate(teacherId(), reportId);
    }

    /**
     * POST /api/v1/teacher/monthly-reports/publish — teacher only; sends the given reports to students (in-app + email)
     * and returns the count.
     */
    @PostMapping("/api/v1/teacher/monthly-reports/publish")
    public Map<String, Integer> publish(@RequestBody PublishMonthlyRequest request) {
        return Map.of("published", monthlyService.publish(teacherId(), request.reportIds() == null ? List.of() : request.reportIds()));
    }

    /** POST /api/v1/teacher/monthly-reports/{reportId}/unpublish — teacher only; withdraws a sent report. */
    @PostMapping("/api/v1/teacher/monthly-reports/{reportId}/unpublish")
    public MonthlyReportResponse unpublish(@PathVariable Long reportId) {
        return monthlyService.unpublish(teacherId(), reportId);
    }

    /**
     * GET /api/v1/teacher/monthly-reports/pdf-zip — teacher only; one zip holding a PDF per student report of the class
     * and month; 404 if the class belongs to another teacher, 400 if no report exists yet.
     */
    @GetMapping("/api/v1/teacher/monthly-reports/pdf-zip")
    public ResponseEntity<byte[]> monthlyPdfZip(@RequestParam Long classId,
                                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate month) {
        byte[] zip = monthlyPdfService.renderZip(monthlyService.classReports(teacherId(), classId, month));
        String name = "bao-cao-thang-%d-%02d-lop-%d.zip".formatted(month.getYear(), month.getMonthValue(), classId);
        return Downloads.attachment(zip, MediaType.parseMediaType("application/zip"), name);
    }

    /** GET /api/v1/teacher/monthly-reports/{reportId}/pdf — teacher only; report PDF. */
    @GetMapping("/api/v1/teacher/monthly-reports/{reportId}/pdf")
    public ResponseEntity<byte[]> monthlyPdf(@PathVariable Long reportId) {
        return pdf(monthlyService.get(teacherId(), reportId));
    }

    /** GET /api/v1/student/monthly-reports — student only; reports sent to the student. */
    @GetMapping("/api/v1/student/monthly-reports")
    public List<MonthlyReportResponse> studentReports() {
        return monthlyService.forStudent(AuthenticatedUser.currentUserId());
    }

    /**
     * GET /api/v1/student/monthly-reports/{reportId}/pdf — student only; PDF of a report sent to the student (404
     * otherwise).
     */
    @GetMapping("/api/v1/student/monthly-reports/{reportId}/pdf")
    public ResponseEntity<byte[]> studentPdf(@PathVariable Long reportId) {
        return pdf(monthlyService.forStudent(AuthenticatedUser.currentUserId(), reportId));
    }

    /** Renders a report as an inline PDF named bao-cao-yyyy-MM.pdf. */
    private ResponseEntity<byte[]> pdf(MonthlyReportResponse report) {
        String name = "bao-cao-" + report.month().getYear() + "-" + String.format("%02d", report.month().getMonthValue()) + ".pdf";
        return Downloads.inline(monthlyPdfService.render(report), MediaType.APPLICATION_PDF, name);
    }

    /** Returns an .xlsx file as a download. */
    private static ResponseEntity<byte[]> xlsx(FileDownload file) {
        return Downloads.attachment(file.content(), Downloads.XLSX, file.fileName());
    }

    /** Id of the signed-in teacher. */
    private static Long teacherId() {
        return AuthenticatedUser.currentUserId();
    }
}
