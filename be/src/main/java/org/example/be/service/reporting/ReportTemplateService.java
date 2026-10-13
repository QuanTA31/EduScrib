package org.example.be.service.reporting;

import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.example.be.exception.ApiException;
import org.example.be.service.storage.StorageService;
import org.example.be.entity.storage.StoredFile;
import org.example.be.repository.storage.StoredFileRepository;
import org.example.be.dto.reporting.ReportingDtos.ExportRequest;
import org.example.be.dto.reporting.ReportingDtos.ExportResponse;
import org.example.be.dto.reporting.ReportingDtos.TemplateGuideResponse;
import org.example.be.dto.reporting.ReportingDtos.TemplateResponse;
import org.example.be.entity.reporting.ReportExport;
import org.example.be.entity.reporting.ReportTemplate;
import org.example.be.repository.reporting.ReportExportRepository;
import org.example.be.repository.reporting.ReportTemplateRepository;
import org.example.be.service.reporting.ExcelTemplateEngine.Problem;
import org.example.be.service.reporting.ReportDataService.Field;
import org.example.be.service.reporting.ReportDataService.ReportData;
import org.example.be.service.reporting.ReportDataService.ReportParams;
import org.example.be.service.reporting.ReportDataService.SourceSpec;
import org.example.be.service.subscription.PlanQuotaService;
import org.example.be.service.subscription.SubscriptionService;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Module R: teachers upload their own .xlsx templates and export them filled with class data. */
@Service
@RequiredArgsConstructor
public class ReportTemplateService {

    /** Size of the on-screen preview per sheet. */
    private static final int PREVIEW_ROWS = 50;
    private static final int PREVIEW_COLUMNS = 15;
    public static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final long DEFAULT_MAX_BYTES = 5L * 1024 * 1024;
    private static final int OUTPUT_HOURS = 24;

    public record FileDownload(String fileName, byte[] content) {
    }

    private final ReportTemplateRepository templateRepository;
    private final ReportExportRepository exportRepository;
    private final StoredFileRepository fileRepository;
    private final StorageService storage;
    private final ReportDataService dataService;
    private final SubscriptionService subscriptionService;
    private final PlanQuotaService planQuotaService;
    private final JsonMapper jsonMapper;

    /** Variable guide for all data sources plus the plan's template limits and current usage. */
    @Transactional(readOnly = true)
    public TemplateGuideResponse guide(Long teacherId) {
        return new TemplateGuideResponse(List.copyOf(ReportDataService.SPECS.values()),
                subscriptionService.limitFor(teacherId, "MAX_REPORT_TEMPLATES"),
                subscriptionService.limitFor(teacherId, "MAX_REPORT_TEMPLATE_BYTES"),
                templateRepository.countByTeacherIdAndDeletedAtIsNull(teacherId));
    }

    /** Teacher's templates, newest first. */
    @Transactional(readOnly = true)
    public List<TemplateResponse> templates(Long teacherId) {
        return templateRepository.findByTeacherIdAndDeletedAtIsNullOrderByCreatedAtDesc(teacherId).stream().map(this::toResponse).toList();
    }

    /**
     * Stores a new template after checking plan limits, size and the storage quota (the file counts towards it);
     * placeholder problems are saved as validation errors (the file is still kept).
     */
    @Transactional
    public TemplateResponse upload(Long teacherId, String name, String description, ReportTemplate.DataSource source,
                                   String fileName, byte[] content) {
        Long maxTemplates = subscriptionService.limitFor(teacherId, "MAX_REPORT_TEMPLATES");
        if (maxTemplates != null && templateRepository.countByTeacherIdAndDeletedAtIsNull(teacherId) >= maxTemplates) {
            throw ApiException.badRequest("Gói hiện tại cho phép tối đa " + maxTemplates + " mẫu báo cáo");
        }
        checkSize(teacherId, content);
        planQuotaService.requireStorage(teacherId, content.length);
        List<Problem> problems = validate(content, source);
        StoredFile file = storage.store(teacherId, StoredFile.Purpose.REPORT_TEMPLATE, fileName, XLSX, content, null);
        ReportTemplate template = new ReportTemplate();
        template.setTeacherId(teacherId);
        template.setTemplateName(name == null || name.isBlank() ? stripExtension(fileName) : name.trim());
        template.setTemplateDescription(description == null || description.isBlank() ? null : description.trim());
        template.setDataSource(source);
        template.setTemplateFileId(file.getId());
        applyValidation(template, problems);
        templateRepository.save(template);
        planQuotaService.refreshStorageUsage(teacherId);
        return toResponse(template);
    }

    /**
     * Replace the file (and/or change the data source) of an existing template; a new file needs storage only for the
     * size difference with the old one.
     */
    @Transactional
    public TemplateResponse update(Long teacherId, Long templateId, String name, String description,
                                   ReportTemplate.DataSource source, String fileName, byte[] content) {
        ReportTemplate template = requireTemplate(teacherId, templateId);
        if (name != null && !name.isBlank()) {
            template.setTemplateName(name.trim());
        }
        template.setTemplateDescription(description == null || description.isBlank() ? null : description.trim());
        if (source != null) {
            template.setDataSource(source);
        }
        byte[] bytes = content;
        if (content != null && content.length > 0) {
            checkSize(teacherId, content);
            StoredFile old = fileRepository.findById(template.getTemplateFileId()).orElse(null);
            long oldSize = old != null && old.getDeletedAt() == null ? old.getSizeBytes() : 0;
            planQuotaService.requireStorage(teacherId, content.length - oldSize);
            StoredFile file = storage.store(teacherId, StoredFile.Purpose.REPORT_TEMPLATE, fileName, XLSX, content, null);
            template.setTemplateFileId(file.getId());
            if (old != null) {
                storage.delete(old);
            }
            planQuotaService.refreshStorageUsage(teacherId);
        } else {
            bytes = storage.read(templateFile(template));
        }
        applyValidation(template, validate(bytes, template.getDataSource()));
        return toResponse(template);
    }

    /** Soft-deletes a template and deletes its file, freeing the storage it used. */
    @Transactional
    public void delete(Long teacherId, Long templateId) {
        ReportTemplate template = requireTemplate(teacherId, templateId);
        template.setDeletedAt(Instant.now());
        fileRepository.findByIdAndDeletedAtIsNull(template.getTemplateFileId()).ifPresent(storage::delete);
        planQuotaService.refreshStorageUsage(teacherId);
    }

    /** Uploaded file of a template owned by the teacher. */
    @Transactional(readOnly = true)
    public FileDownload templateFileDownload(Long teacherId, Long templateId) {
        ReportTemplate template = requireTemplate(teacherId, templateId);
        StoredFile file = templateFile(template);
        return new FileDownload(file.getOriginalFileName(), storage.read(file));
    }

    /**
     * Ready-made starting template for a data source: headers + one {{row.*}} line with every field; GRADES also gets
     * a {{component_N.period}} line above the component column titles.
     */
    public FileDownload sample(ReportTemplate.DataSource source) {
        SourceSpec spec = ReportDataService.SPECS.get(source);
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet(spec.label());
            CellStyle title = workbook.createCellStyle();
            Font big = workbook.createFont();
            big.setBold(true);
            big.setFontHeightInPoints((short) 14);
            title.setFont(big);
            CellStyle header = workbook.createCellStyle();
            Font bold = workbook.createFont();
            bold.setBold(true);
            header.setFont(bold);
            header.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            Row r0 = sheet.createRow(0);
            r0.createCell(0).setCellValue(spec.label().toUpperCase() + (spec.needsTest() ? " – {{test.title}}" : " – {{class.name}}"));
            r0.getCell(0).setCellStyle(title);
            sheet.createRow(1).createCell(0).setCellValue("Giáo viên: {{teacher.name}}    Ngày xuất: {{today}}"
                    + (spec.needsPeriod() ? "    Kỳ: {{period.from}} – {{period.to}}" : ""));
            List<Field> fields = spec.rowFields().stream()
                    .filter(f -> !f.key().matches("row\\.component_([4-9]|10)")).toList();
            // GRADES: a sub-heading row with each component's period ("Tháng 09/2026") just above its column title
            Row periodRow = fields.stream().anyMatch(f -> f.key().matches("row\\.component_\\d+")) ? sheet.createRow(2) : null;
            Row headerRow = sheet.createRow(3);
            Row templateRow = sheet.createRow(4);
            for (int i = 0; i < fields.size(); i++) {
                Field f = fields.get(i);
                if (periodRow != null && f.key().matches("row\\.component_\\d+")) {
                    periodRow.createCell(i).setCellValue("{{" + f.key().substring(4) + ".period}}");
                }
                String label = f.key().matches("row\\.component_\\d+")
                        ? "{{" + f.key().substring(4) + ".name}}" : f.label();
                headerRow.createCell(i).setCellValue(label);
                headerRow.getCell(i).setCellStyle(header);
                templateRow.createCell(i).setCellValue("{{" + f.key() + "}}");
                sheet.setColumnWidth(i, Math.max(12, Math.min(30, f.label().length() + 4)) * 256);
            }
            sheet.createRow(6).createCell(0).setCellValue("Tổng số: {{row_count}}");
            workbook.write(out);
            return new FileDownload("mau-" + source.name().toLowerCase().replace('_', '-') + ".xlsx", out.toByteArray());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ----- exports -----

    /**
     * Fills a valid template with data for the given class/test/period and stores the output for a few hours; failures
     * are recorded on the export.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public ExportResponse export(Long teacherId, Long templateId, ExportRequest request) {
        ReportTemplate template = requireTemplate(teacherId, templateId);
        if (template.getValidationStatus() != ReportTemplate.Validation.VALID) {
            throw ApiException.badRequest("Mẫu còn lỗi, hãy sửa và tải lại trước khi xuất");
        }
        ReportExport export = new ReportExport();
        export.setTeacherId(teacherId);
        export.setTemplateId(templateId);
        export.setExportParameters(jsonMapper.writeValueAsString(request));
        export.setExportStatus(ReportExport.Status.RUNNING);
        exportRepository.save(export);
        try {
            ReportData data = dataService.load(teacherId, template.getDataSource(), new ReportParams(request.classId(),
                    request.testId(), request.from(), request.to(), request.componentIds()));
            byte[] output = ExcelTemplateEngine.fill(storage.read(templateFile(template)), data.singles(), data.rows());
            String fileName = template.getTemplateName().replaceAll("[\\\\/:*?\"<>|]", "_") + ".xlsx";
            StoredFile file = storage.store(teacherId, StoredFile.Purpose.REPORT_OUTPUT, fileName, XLSX, output,
                    Instant.now().plus(OUTPUT_HOURS, ChronoUnit.HOURS));
            export.setOutputFileId(file.getId());
            export.setExportStatus(ReportExport.Status.SUCCEEDED);
        } catch (ApiException e) {
            export.setExportStatus(ReportExport.Status.FAILED);
            export.setErrorMessage(e.getMessage());
            export.setCompletedAt(Instant.now());
            throw e;
        } catch (RuntimeException e) {
            export.setExportStatus(ReportExport.Status.FAILED);
            export.setErrorMessage("Không đổ được dữ liệu vào mẫu: " + e.getMessage());
        }
        export.setCompletedAt(Instant.now());
        return toResponse(export, template);
    }

    /**
     * Fills the template like {@link #export} but stores nothing: returns the first rows of each sheet as displayed text
     * so the teacher can check the result before exporting. Same tenant checks as the export.
     */
    @Transactional(readOnly = true)
    public List<ExcelTemplateEngine.SheetGrid> preview(Long teacherId, Long templateId, ExportRequest request) {
        ReportTemplate template = requireTemplate(teacherId, templateId);
        if (template.getValidationStatus() != ReportTemplate.Validation.VALID) {
            throw ApiException.badRequest("Mẫu còn lỗi, hãy sửa và tải lại trước khi xem trước");
        }
        ReportData data = dataService.load(teacherId, template.getDataSource(), new ReportParams(request.classId(),
                request.testId(), request.from(), request.to(), request.componentIds()));
        byte[] output = ExcelTemplateEngine.fill(storage.read(templateFile(template)), data.singles(), data.rows());
        return ExcelTemplateEngine.grid(output, PREVIEW_ROWS, PREVIEW_COLUMNS);
    }

    /** The teacher's 30 most recent exports. */
    @Transactional(readOnly = true)
    public List<ExportResponse> exports(Long teacherId) {
        List<ReportExport> exports = exportRepository.findByTeacherIdOrderByRequestedAtDesc(teacherId, PageRequest.of(0, 30));
        Map<Long, ReportTemplate> templates = templateRepository.findAllById(exports.stream().map(ReportExport::getTemplateId)
                .distinct().toList()).stream().collect(Collectors.toMap(ReportTemplate::getId, t -> t));
        return exports.stream().map(e -> toResponse(e, templates.get(e.getTemplateId()))).toList();
    }

    /** Generated report file; 404 when expired (output files are kept only a few hours). */
    @Transactional(readOnly = true)
    public FileDownload exportDownload(Long teacherId, Long exportId) {
        ReportExport export = exportRepository.findByIdAndTeacherId(exportId, teacherId)
                .orElseThrow(() -> ApiException.notFound("báo cáo"));
        StoredFile file = export.getOutputFileId() == null ? null
                : fileRepository.findByIdAndDeletedAtIsNull(export.getOutputFileId()).orElse(null);
        if (file == null) {
            throw ApiException.notFound("tệp báo cáo (tệp chỉ lưu " + OUTPUT_HOURS + " giờ, hãy xuất lại)");
        }
        return new FileDownload(file.getOriginalFileName(), storage.read(file));
    }

    // ----- helpers -----

    /** Checks every placeholder of the template against the fields of its data source. */
    private List<Problem> validate(byte[] content, ReportTemplate.DataSource source) {
        SourceSpec spec = ReportDataService.SPECS.get(source);
        Set<String> allowed = new java.util.HashSet<>();
        spec.singles().forEach(f -> allowed.add(f.key()));
        spec.rowFields().forEach(f -> allowed.add(f.key()));
        try (XSSFWorkbook workbook = ExcelTemplateEngine.open(content)) {
            return ExcelTemplateEngine.validate(workbook, allowed);
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest(e.getMessage());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Stores VALID/INVALID and the list of problems as JSON. */
    private void applyValidation(ReportTemplate template, List<Problem> problems) {
        template.setValidationStatus(problems.isEmpty() ? ReportTemplate.Validation.VALID : ReportTemplate.Validation.INVALID);
        template.setValidationErrors(problems.isEmpty() ? null : jsonMapper.writeValueAsString(problems));
    }

    /** Rejects template files larger than the plan's limit (or the default). */
    private void checkSize(Long teacherId, byte[] content) {
        Long max = subscriptionService.limitFor(teacherId, "MAX_REPORT_TEMPLATE_BYTES");
        long limit = max != null ? max : DEFAULT_MAX_BYTES;
        if (content.length > limit) {
            throw ApiException.badRequest("Tệp mẫu vượt quá " + (limit / 1024) + " KB");
        }
    }

    /** Loads a template owned by the teacher; 404 otherwise. */
    private ReportTemplate requireTemplate(Long teacherId, Long templateId) {
        return templateRepository.findByIdAndTeacherIdAndDeletedAtIsNull(templateId, teacherId)
                .orElseThrow(() -> ApiException.notFound("mẫu báo cáo"));
    }

    /** Stored file of a template. */
    private StoredFile templateFile(ReportTemplate template) {
        return fileRepository.findByIdAndDeletedAtIsNull(template.getTemplateFileId())
                .orElseThrow(() -> ApiException.notFound("tệp mẫu"));
    }

    /** Template DTO with problems, file info and placeholder count. */
    private TemplateResponse toResponse(ReportTemplate t) {
        StoredFile file = fileRepository.findById(t.getTemplateFileId()).orElse(null);
        List<Problem> problems = t.getValidationErrors() == null ? List.of()
                : jsonMapper.readValue(t.getValidationErrors(), new TypeReference<List<Problem>>() {
        });
        int placeholders = 0;
        if (file != null && file.getDeletedAt() == null) {
            try (XSSFWorkbook workbook = ExcelTemplateEngine.open(storage.read(file))) {
                placeholders = ExcelTemplateEngine.scan(workbook).size();
            } catch (IOException | RuntimeException ignored) {
                // unreadable file is reported by validation
            }
        }
        return new TemplateResponse(t.getId(), t.getTemplateName(), t.getTemplateDescription(), t.getDataSource(),
                ReportDataService.SPECS.get(t.getDataSource()).label(), t.getValidationStatus(), problems,
                file != null ? file.getOriginalFileName() : null, file != null ? file.getSizeBytes() : 0, placeholders,
                t.getCreatedAt());
    }

    /**
     * Export DTO with a readable parameter summary (period, "N đầu điểm" when components were chosen) and whether the
     * file can still be downloaded.
     */
    private ExportResponse toResponse(ReportExport e, ReportTemplate template) {
        Map<String, Object> params = e.getExportParameters() == null ? Map.of()
                : jsonMapper.readValue(e.getExportParameters(), new TypeReference<LinkedHashMap<String, Object>>() {
        });
        List<String> parts = new ArrayList<>();
        if (params.get("from") != null || params.get("to") != null) {
            parts.add(params.getOrDefault("from", "…") + " → " + params.getOrDefault("to", "…"));
        }
        if (params.get("componentIds") instanceof List<?> ids && !ids.isEmpty()) {
            parts.add(ids.size() + " đầu điểm");
        }
        boolean downloadable = e.getExportStatus() == ReportExport.Status.SUCCEEDED && e.getOutputFileId() != null
                && fileRepository.findByIdAndDeletedAtIsNull(e.getOutputFileId()).isPresent();
        return new ExportResponse(e.getId(), e.getTemplateId(), template != null ? template.getTemplateName() : null,
                e.getExportStatus(), e.getErrorMessage(), e.getRequestedAt(), e.getCompletedAt(), downloadable,
                String.join(", ", parts));
    }

    /** File name without extension, used as the default template name. */
    private static String stripExtension(String fileName) {
        if (fileName == null) {
            return "Mẫu báo cáo";
        }
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }
}
