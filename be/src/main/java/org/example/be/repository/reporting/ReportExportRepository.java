package org.example.be.repository.reporting;

import org.example.be.entity.reporting.ReportExport;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ReportExportRepository extends JpaRepository<ReportExport, Long> {

    /** Teacher's export history, newest first. */
    List<ReportExport> findByTeacherIdOrderByRequestedAtDesc(Long teacherId, Pageable page);

    /** Export by id scoped to the owning teacher (tenant check). */
    Optional<ReportExport> findByIdAndTeacherId(Long id, Long teacherId);
}
