package org.example.be.repository.classroom;

import org.example.be.entity.classroom.AbsenceRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface AbsenceRequestRepository extends JpaRepository<AbsenceRequest, Long> {

    /** Teacher's requests with the given statuses, newest first. */
    List<AbsenceRequest> findByTeacherIdAndRequestStatusInOrderByCreatedAtDesc(Long teacherId,
                                                                               Collection<AbsenceRequest.Status> statuses);

    /** Request by id scoped to the owning teacher (tenant check). */
    Optional<AbsenceRequest> findByIdAndTeacherId(Long id, Long teacherId);

    /** Requests of the given enrollments (a student's own requests), newest first. */
    List<AbsenceRequest> findByEnrollmentIdInOrderByCreatedAtDesc(Collection<Long> enrollmentIds);

    /** Whether the enrollment already has a request with the given status for the session. */
    boolean existsBySessionIdAndEnrollmentIdAndRequestStatus(Long sessionId, Long enrollmentId, AbsenceRequest.Status status);

    /** Counts the teacher's requests with the given status (dashboard badge). */
    long countByTeacherIdAndRequestStatus(Long teacherId, AbsenceRequest.Status status);
}
