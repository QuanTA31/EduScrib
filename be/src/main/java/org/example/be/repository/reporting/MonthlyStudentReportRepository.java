package org.example.be.repository.reporting;

import org.example.be.entity.reporting.MonthlyStudentReport;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MonthlyStudentReportRepository extends JpaRepository<MonthlyStudentReport, Long> {

    /** Reports of a class for one month. */
    List<MonthlyStudentReport> findByClassIdAndReportMonthOrderById(Long classId, LocalDate reportMonth);

    /** The report of an enrollment for one month, if generated. */
    Optional<MonthlyStudentReport> findByEnrollmentIdAndReportMonth(Long enrollmentId, LocalDate reportMonth);

    /** Report by id scoped to the owning teacher (tenant check). */
    Optional<MonthlyStudentReport> findByIdAndTeacherId(Long id, Long teacherId);

    /** Published reports of the given enrollments, newest month first. */
    List<MonthlyStudentReport> findByEnrollmentIdInAndPublishedAtIsNotNullOrderByReportMonthDesc(Collection<Long> enrollmentIds);
}
