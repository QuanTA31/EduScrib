package org.example.be.repository.classroom;

import org.example.be.entity.classroom.ClassJoinRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface ClassJoinRequestRepository extends JpaRepository<ClassJoinRequest, Long> {

    /** Whether the student already has a request with the given status for the class. */
    boolean existsByClassIdAndStudentIdAndRequestStatus(Long classId, Long studentId, ClassJoinRequest.Status status);

    /** A student's join requests, newest first. */
    List<ClassJoinRequest> findByStudentIdOrderByCreatedAtDesc(Long studentId);

    /** Pending join requests for all classes of a teacher, oldest first. */
    @Query("""
            select r from ClassJoinRequest r, Classroom c
            where r.classId = c.id and c.teacherId = :teacherId
              and r.requestStatus = org.example.be.entity.classroom.ClassJoinRequest.Status.PENDING
            order by r.createdAt
            """)
    List<ClassJoinRequest> findPendingForTeacher(Long teacherId);
}
