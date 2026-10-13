package org.example.be.service.grading;

import lombok.RequiredArgsConstructor;
import org.example.be.exception.ApiException;
import org.example.be.dto.grading.GradingDtos.GradeStructure;
import org.example.be.dto.grading.GradingDtos.GradeTemplateResponse;
import org.example.be.dto.grading.GradingDtos.GradebookResponse;
import org.example.be.dto.grading.GradingDtos.StructureComponent;
import org.example.be.entity.grading.GradeStructureTemplate;
import org.example.be.repository.grading.GradeStructureTemplateRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Grade book templates of a teacher (Module G: "sao chép từ mẫu của giáo viên"): save a class's structure under a
 * name, apply it to a class that has no components yet. Scores and publication are never part of a template.
 */
@Service
@RequiredArgsConstructor
public class GradeTemplateService {

    private static final int MAX_TEMPLATES = 50;

    private final GradeStructureTemplateRepository templateRepository;
    private final GradebookService gradebookService;
    private final JsonMapper jsonMapper;

    /** The teacher's templates, most recently changed first. */
    @Transactional(readOnly = true)
    public List<GradeTemplateResponse> list(Long teacherId) {
        return templateRepository.findByTeacherIdAndDeletedAtIsNullOrderByUpdatedAtDesc(teacherId).stream()
                .map(this::toResponse).toList();
    }

    /**
     * Saves the current structure of the teacher's class as a named template; a template with the same name is
     * overwritten. 404 for another teacher's class; a class without components is refused.
     */
    @Transactional
    public GradeTemplateResponse saveFromClass(Long teacherId, Long classId, String templateName) {
        GradeStructure structure = gradebookService.structureOf(teacherId, classId);
        if (structure.components().isEmpty()) {
            throw ApiException.badRequest("Lớp chưa có đầu điểm để lưu thành mẫu");
        }
        String name = templateName.trim();
        GradeStructureTemplate template = templateRepository.findByTeacherIdAndDeletedAtIsNullOrderByUpdatedAtDesc(teacherId)
                .stream().filter(t -> t.getTemplateName().equalsIgnoreCase(name)).findFirst().orElse(null);
        if (template == null) {
            if (templateRepository.findByTeacherIdAndDeletedAtIsNullOrderByUpdatedAtDesc(teacherId).size() >= MAX_TEMPLATES) {
                throw ApiException.badRequest("Tối đa " + MAX_TEMPLATES + " mẫu bảng điểm");
            }
            template = new GradeStructureTemplate();
            template.setTeacherId(teacherId);
        }
        template.setTemplateName(name);
        template.setStructure(jsonMapper.writeValueAsString(structure));
        return toResponse(templateRepository.save(template));
    }

    /** Applies a template of the teacher to a class without components (404 when either belongs to someone else). */
    @Transactional
    public GradebookResponse applyToClass(Long teacherId, Long classId, Long templateId) {
        GradeStructureTemplate template = require(teacherId, templateId);
        return gradebookService.applyStructure(teacherId, classId, structureOf(template));
    }

    /** Soft-deletes a template of the teacher; classes created from it are not affected. */
    @Transactional
    public void delete(Long teacherId, Long templateId) {
        require(teacherId, templateId).setDeletedAt(Instant.now());
    }

    /** Loads a live template of the teacher; 404 otherwise. */
    private GradeStructureTemplate require(Long teacherId, Long templateId) {
        return templateRepository.findByIdAndTeacherIdAndDeletedAtIsNull(templateId, teacherId)
                .orElseThrow(() -> ApiException.notFound("mẫu bảng điểm"));
    }

    /** Parses the stored structure JSON. */
    private GradeStructure structureOf(GradeStructureTemplate template) {
        return jsonMapper.readValue(template.getStructure(), GradeStructure.class);
    }

    /** Template DTO with its components and total weight. */
    private GradeTemplateResponse toResponse(GradeStructureTemplate template) {
        GradeStructure structure = structureOf(template);
        BigDecimal total = structure.components().stream().map(StructureComponent::weightPercent)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new GradeTemplateResponse(template.getId(), template.getTemplateName(), structure.components().size(), total,
                structure.components(), template.getUpdatedAt());
    }
}
