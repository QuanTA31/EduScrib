package org.example.be.repository.reporting;

import org.example.be.entity.reporting.ReportTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ReportTemplateRepository extends JpaRepository<ReportTemplate, Long> {

    /** Teacher's active templates, newest first. */
    List<ReportTemplate> findByTeacherIdAndDeletedAtIsNullOrderByCreatedAtDesc(Long teacherId);

    /** Template by id scoped to the owning teacher (tenant check). */
    Optional<ReportTemplate> findByIdAndTeacherIdAndDeletedAtIsNull(Long id, Long teacherId);

    /** Counts the teacher's active templates (plan limit check). */
    long countByTeacherIdAndDeletedAtIsNull(Long teacherId);
}
