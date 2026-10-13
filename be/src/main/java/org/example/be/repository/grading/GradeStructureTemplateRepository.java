package org.example.be.repository.grading;

import org.example.be.entity.grading.GradeStructureTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface GradeStructureTemplateRepository extends JpaRepository<GradeStructureTemplate, Long> {

    /** The teacher's live templates, most recently changed first. */
    List<GradeStructureTemplate> findByTeacherIdAndDeletedAtIsNullOrderByUpdatedAtDesc(Long teacherId);

    /** Template by id scoped to the owning teacher (tenant check). */
    Optional<GradeStructureTemplate> findByIdAndTeacherIdAndDeletedAtIsNull(Long id, Long teacherId);

    /** Whether the teacher already has a live template with this name (case-insensitive). */
    boolean existsByTeacherIdAndTemplateNameIgnoreCaseAndDeletedAtIsNull(Long teacherId, String templateName);
}
