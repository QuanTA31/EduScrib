package org.example.be.repository.portfolio;

import org.example.be.entity.portfolio.EnrollmentLead;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface EnrollmentLeadRepository extends JpaRepository<EnrollmentLead, Long> {

    /** Teacher's enquiries, newest first. */
    List<EnrollmentLead> findByTeacherIdOrderByCreatedAtDesc(Long teacherId);

    /** Enquiry by id scoped to the owning teacher (tenant check). */
    Optional<EnrollmentLead> findByIdAndTeacherId(Long id, Long teacherId);

    /** Counts the teacher's enquiries with the given status. */
    long countByTeacherIdAndLeadStatus(Long teacherId, EnrollmentLead.Status status);
}
