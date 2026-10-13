package org.example.be.controller.grading;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.be.auth.security.AuthenticatedUser;
import org.example.be.dto.grading.GradingDtos.ComponentRequest;
import org.example.be.dto.grading.GradingDtos.ComponentResponse;
import org.example.be.dto.grading.GradingDtos.GradeSettingsRequest;
import org.example.be.dto.grading.GradingDtos.GradebookResponse;
import org.example.be.dto.grading.GradingDtos.GradeTemplateResponse;
import org.example.be.dto.grading.GradingDtos.SaveTemplateRequest;
import org.example.be.service.grading.GradeTemplateService;
import java.util.List;
import org.example.be.util.Downloads;
import org.springframework.http.ResponseEntity;
import org.example.be.dto.grading.GradingDtos.ItemRequest;
import org.example.be.dto.grading.GradingDtos.ItemResponse;
import org.example.be.dto.grading.GradingDtos.SaveScoresRequest;
import org.example.be.service.grading.GradebookService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/teacher")
@RequiredArgsConstructor
public class TeacherGradebookController {

    private final GradebookService gradebookService;
    private final GradeTemplateService templateService;

    /**
     * GET /api/v1/teacher/classes/{classId}/gradebook — teacher only; components, score columns, scores, averages and
     * final grades of a class.
     */
    @GetMapping("/classes/{classId}/gradebook")
    public GradebookResponse gradebook(@PathVariable Long classId) {
        return gradebookService.gradebook(teacherId(), classId);
    }

    /**
     * POST /api/v1/teacher/classes/{classId}/grade-components — teacher only; adds a weighted grade component (total
     * weight ≤ 100%).
     */
    @PostMapping("/classes/{classId}/grade-components")
    public ComponentResponse createComponent(@PathVariable Long classId, @Valid @RequestBody ComponentRequest request) {
        return gradebookService.createComponent(teacherId(), classId, request);
    }

    /** PUT /api/v1/teacher/grade-components/{componentId} — teacher only; renames or reweights a component. */
    @PutMapping("/grade-components/{componentId}")
    public ComponentResponse updateComponent(@PathVariable Long componentId, @Valid @RequestBody ComponentRequest request) {
        return gradebookService.updateComponent(teacherId(), componentId, request);
    }

    /**
     * DELETE /api/v1/teacher/grade-components/{componentId} — teacher only; removes a component and its score columns.
     */
    @DeleteMapping("/grade-components/{componentId}")
    public void deleteComponent(@PathVariable Long componentId) {
        gradebookService.deleteComponent(teacherId(), componentId);
    }

    /**
     * POST /api/v1/teacher/grade-components/{componentId}/publish — teacher only; publishes or hides a component's
     * scores to students.
     */
    @PostMapping("/grade-components/{componentId}/publish")
    public ComponentResponse publish(@PathVariable Long componentId, @RequestParam boolean published) {
        return gradebookService.setPublished(teacherId(), componentId, published);
    }

    /** POST /api/v1/teacher/grade-components/{componentId}/items — teacher only; adds a score column to a component. */
    @PostMapping("/grade-components/{componentId}/items")
    public ItemResponse addItem(@PathVariable Long componentId, @Valid @RequestBody ItemRequest request) {
        return gradebookService.addItem(teacherId(), componentId, request);
    }

    /** DELETE /api/v1/teacher/grade-items/{itemId} — teacher only; removes a score column. */
    @DeleteMapping("/grade-items/{itemId}")
    public void deleteItem(@PathVariable Long itemId) {
        gradebookService.deleteItem(teacherId(), itemId);
    }

    /**
     * PUT /api/v1/teacher/classes/{classId}/grade-scores — teacher only; saves (or clears) scores and returns the
     * updated gradebook.
     */
    @PutMapping("/classes/{classId}/grade-scores")
    public GradebookResponse saveScores(@PathVariable Long classId, @Valid @RequestBody SaveScoresRequest request) {
        return gradebookService.saveScores(teacherId(), classId, request);
    }

    /**
     * POST /api/v1/teacher/classes/{classId}/final-grade/publish — teacher only; publishes or hides the final grade.
     */
    @PostMapping("/classes/{classId}/final-grade/publish")
    public void publishFinal(@PathVariable Long classId, @RequestParam boolean published) {
        gradebookService.setFinalPublished(teacherId(), classId, published);
    }

    /** PUT /api/v1/teacher/classes/{classId}/grade-settings — teacher only; rounding and passing score of the final grade. */
    @PutMapping("/classes/{classId}/grade-settings")
    public GradebookResponse updateSettings(@PathVariable Long classId, @Valid @RequestBody GradeSettingsRequest request) {
        return gradebookService.updateSettings(teacherId(), classId, request);
    }

    /**
     * POST /api/v1/teacher/classes/{classId}/grade-components/copy-from/{sourceClassId} — teacher only; copies the grade
     * book structure of another class (no scores) into a class without components.
     */
    @PostMapping("/classes/{classId}/grade-components/copy-from/{sourceClassId}")
    public GradebookResponse copyStructure(@PathVariable Long classId, @PathVariable Long sourceClassId) {
        return gradebookService.copyStructure(teacherId(), classId, sourceClassId);
    }

    /** GET /api/v1/teacher/grade-templates — teacher only; the teacher's saved grade book templates. */
    @GetMapping("/grade-templates")
    public List<GradeTemplateResponse> gradeTemplates() {
        return templateService.list(teacherId());
    }

    /**
     * POST /api/v1/teacher/classes/{classId}/grade-templates — teacher only; saves the class's grade book structure as a
     * named template (same name overwrites). 404 for another teacher's class.
     */
    @PostMapping("/classes/{classId}/grade-templates")
    public GradeTemplateResponse saveGradeTemplate(@PathVariable Long classId, @Valid @RequestBody SaveTemplateRequest request) {
        return templateService.saveFromClass(teacherId(), classId, request.templateName());
    }

    /**
     * POST /api/v1/teacher/classes/{classId}/grade-components/from-template/{templateId} — teacher only; applies a saved
     * template to a class without components. 404 when the class or template belongs to another teacher.
     */
    @PostMapping("/classes/{classId}/grade-components/from-template/{templateId}")
    public GradebookResponse applyGradeTemplate(@PathVariable Long classId, @PathVariable Long templateId) {
        return templateService.applyToClass(teacherId(), classId, templateId);
    }

    /** DELETE /api/v1/teacher/grade-templates/{templateId} — teacher only; deletes a saved template. */
    @DeleteMapping("/grade-templates/{templateId}")
    public void deleteGradeTemplate(@PathVariable Long templateId) {
        templateService.delete(teacherId(), templateId);
    }

    /** GET /api/v1/teacher/classes/{classId}/gradebook/export — teacher only; the class grade book as Excel. */
    @GetMapping("/classes/{classId}/gradebook/export")
    public ResponseEntity<byte[]> exportGradebook(@PathVariable Long classId) {
        return Downloads.attachment(gradebookService.exportExcel(teacherId(), classId), Downloads.XLSX, "bang-diem.xlsx");
    }

    /** Id of the signed-in teacher. */
    private static Long teacherId() {
        return AuthenticatedUser.currentUserId();
    }
}
