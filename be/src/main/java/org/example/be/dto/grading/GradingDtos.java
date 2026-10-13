package org.example.be.dto.grading;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.example.be.entity.grading.GradeComponent;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class GradingDtos {

    /** Holder of nested DTO records; not instantiable. */
    private GradingDtos() {
    }

    public record ComponentRequest(
            @NotBlank(message = "Nhập tên đầu điểm") @Size(max = 100) String componentName,
            @NotNull @DecimalMin(value = "0.01", message = "Trọng số phải lớn hơn 0")
            @DecimalMax(value = "100", message = "Trọng số tối đa 100%") BigDecimal weightPercent,
            @Size(max = 500) String description,
            Integer displayOrder,
            /** MANUAL (default) or ATTENDANCE; only used when creating the component. */
            GradeComponent.SourceType sourceType,
            /** Null (not sent) keeps the current value on update and means false on create. */
            Boolean dropLowest,
            /** Grading period; null means NONE on create and keeps the current period on update. */
            GradeComponent.PeriodType periodType,
            /** Anchor (any day inside the period) or the first day of a COURSE. */
            LocalDate periodStart,
            /** Last day of a COURSE; ignored for other period types. */
            LocalDate periodEnd) {

        /** Manual component without dropping the lowest score (kept for existing callers). */
        public ComponentRequest(String componentName, BigDecimal weightPercent, String description, Integer displayOrder) {
            this(componentName, weightPercent, description, displayOrder, null, false, null, null, null);
        }

        /** Component without a grading period (kept for existing callers). */
        public ComponentRequest(String componentName, BigDecimal weightPercent, String description, Integer displayOrder,
                                GradeComponent.SourceType sourceType, Boolean dropLowest) {
            this(componentName, weightPercent, description, displayOrder, sourceType, dropLowest, null, null, null);
        }
    }

    /** Rounding of the final grade (0–2 decimals) and the passing score (null = not used). */
    public record GradeSettingsRequest(@Min(0) @Max(2) int decimalPlaces,
                                       @DecimalMin(value = "0", message = "Điểm đạt từ 0 đến 10")
                                       @DecimalMax(value = "10", message = "Điểm đạt từ 0 đến 10") BigDecimal passingScore) {
    }

    public record ItemRequest(@NotBlank(message = "Nhập tên cột điểm") @Size(max = 100) String itemName,
                              LocalDate assessedOn) {
    }

    /**
     * score = null removes the score (and its note). note: teacher's remark on this score; null keeps the current
     * note, "" clears it.
     */
    public record ScoreItem(@NotNull Long gradeItemId, @NotNull Long enrollmentId,
                            @DecimalMin(value = "0", message = "Điểm từ 0 đến 10")
                            @DecimalMax(value = "10", message = "Điểm từ 0 đến 10") BigDecimal score,
                            @Size(max = 500, message = "Nhận xét tối đa 500 ký tự") String note) {

        /** Score without touching the note (kept for existing callers). */
        public ScoreItem(Long gradeItemId, Long enrollmentId, BigDecimal score) {
            this(gradeItemId, enrollmentId, score, null);
        }
    }

    public record SaveScoresRequest(@NotEmpty @Valid List<ScoreItem> scores) {
    }

    public record ItemResponse(Long id, String itemName, LocalDate assessedOn) {
    }

    public record ComponentResponse(Long id, String componentName, BigDecimal weightPercent, String description,
                                    int displayOrder, boolean published, List<ItemResponse> items,
                                    GradeComponent.SourceType sourceType, boolean dropLowest,
                                    GradeComponent.PeriodType periodType, LocalDate periodStart, LocalDate periodEnd,
                                    String periodLabel) {
    }

    /**
     * scores: gradeItemId -> score; componentAverages: componentId -> average (2 decimals); notes: gradeItemId -> the
     * teacher's remark on that score.
     */
    public record GradebookRow(Long enrollmentId, Long studentId, String displayName, boolean hasAccount,
                               Map<Long, BigDecimal> scores, Map<Long, BigDecimal> componentAverages,
                               BigDecimal finalScore, Boolean passed, Map<Long, String> notes) {
    }

    public record GradebookResponse(Long classId, String className, BigDecimal totalWeightPercent,
                                    boolean finalGradePublished, List<ComponentResponse> components,
                                    List<GradebookRow> rows, int decimalPlaces, BigDecimal passingScore) {
    }

    /** What a student may see: names/weights always, scores only for published components. */
    public record StudentComponentView(String componentName, BigDecimal weightPercent, boolean published,
                                       BigDecimal average, List<StudentItemView> items,
                                       GradeComponent.SourceType sourceType) {
    }

    /** note: the teacher's remark on the score (only for published components). */
    public record StudentItemView(String itemName, BigDecimal score, String note) {
    }

    /** Structure of a grade book, without scores: copied between classes or kept as a teacher template. */
    public record GradeStructure(int decimalPlaces, BigDecimal passingScore, List<StructureComponent> components) {
    }

    public record StructureComponent(String componentName, BigDecimal weightPercent, String description, int displayOrder,
                                     GradeComponent.SourceType sourceType, boolean dropLowest, List<String> items) {
    }

    public record SaveTemplateRequest(@NotBlank(message = "Nhập tên mẫu") @Size(max = 100) String templateName) {
    }

    /** A teacher's saved grade structure with a short summary ("Miệng 10% · 15 phút 20% …"). */
    public record GradeTemplateResponse(Long id, String templateName, int componentCount, BigDecimal totalWeightPercent,
                                        List<StructureComponent> components, java.time.Instant updatedAt) {
    }

    public record StudentGradesResponse(Long classId, String className, String teacherName,
                                        List<StudentComponentView> components, boolean finalGradePublished,
                                        BigDecimal finalScore, BigDecimal passingScore, Boolean passed) {
    }
}
