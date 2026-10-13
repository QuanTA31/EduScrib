package org.example.be.repository.classroom;

import org.example.be.entity.classroom.ClassEnrollment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ClassEnrollmentRepository extends JpaRepository<ClassEnrollment, Long> {

    /** Enrollments of a class that are not withdrawn (active or paused). */
    @Query("""
            select e from ClassEnrollment e
            where e.classId = :classId and e.deletedAt is null
              and e.enrollmentStatus <> org.example.be.entity.classroom.ClassEnrollment.Status.WITHDRAWN
            """)
    List<ClassEnrollment> findCurrentByClassId(Long classId);

    /** All non-deleted enrollments of a class, including withdrawn ones. */
    List<ClassEnrollment> findByClassIdAndDeletedAtIsNull(Long classId);

    /** Enrollment by id scoped to the owning teacher (tenant check). */
    Optional<ClassEnrollment> findByIdAndTeacherIdAndDeletedAtIsNull(Long id, Long teacherId);

    /** The student's current (not withdrawn) enrollment in a class, if any. */
    @Query("""
            select e from ClassEnrollment e
            where e.classId = :classId and e.studentId = :studentId and e.deletedAt is null
              and e.enrollmentStatus <> org.example.be.entity.classroom.ClassEnrollment.Status.WITHDRAWN
            """)
    Optional<ClassEnrollment> findCurrent(Long classId, Long studentId);

    /** All non-deleted enrollments of a student across every teacher. */
    List<ClassEnrollment> findByStudentIdAndDeletedAtIsNull(Long studentId);

    /** Non-deleted enrollments of a student with one teacher. */
    List<ClassEnrollment> findByTeacherIdAndStudentIdAndDeletedAtIsNull(Long teacherId, Long studentId);

    /** All non-deleted enrollments owned by a teacher. */
    List<ClassEnrollment> findByTeacherIdAndDeletedAtIsNull(Long teacherId);

    /** Teacher's non-deleted enrollments with the given status. */
    List<ClassEnrollment> findByTeacherIdAndEnrollmentStatusAndDeletedAtIsNull(Long teacherId, ClassEnrollment.Status status);

    /** [classId, count] of non-deleted enrollments with the given status, for many classes at once. */
    @Query("""
            select e.classId, count(e) from ClassEnrollment e
            where e.classId in :classIds and e.enrollmentStatus = :status and e.deletedAt is null
            group by e.classId
            """)
    List<Object[]> countByClassIds(java.util.Collection<Long> classIds, ClassEnrollment.Status status);

    /** Counts non-deleted enrollments of a class with the given status. */
    long countByClassIdAndEnrollmentStatusAndDeletedAtIsNull(Long classId, ClassEnrollment.Status status);

    /** Enrollments by ids (no tenant filter — callers must check ownership). */
    List<ClassEnrollment> findByIdIn(Collection<Long> ids);
}
