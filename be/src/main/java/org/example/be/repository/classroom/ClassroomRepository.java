package org.example.be.repository.classroom;

import org.example.be.entity.classroom.ClassStatus;
import org.example.be.entity.classroom.Classroom;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ClassroomRepository extends JpaRepository<Classroom, Long> {

    /** Teacher's non-deleted classes, newest first. */
    List<Classroom> findByTeacherIdAndDeletedAtIsNullOrderByCreatedAtDesc(Long teacherId);

    /** Class by id scoped to the owning teacher (tenant check). */
    Optional<Classroom> findByIdAndTeacherIdAndDeletedAtIsNull(Long id, Long teacherId);

    /** All non-deleted classes with the given status, across teachers (used by scheduled jobs). */
    List<Classroom> findByClassStatusAndDeletedAtIsNull(ClassStatus status);

    /** Counts the teacher's non-deleted classes in any of the given statuses (plan limit check). */
    long countByTeacherIdAndClassStatusInAndDeletedAtIsNull(Long teacherId, Collection<ClassStatus> statuses);

    /** Whether any class (any teacher, deleted included) already uses this join code (codes are globally unique). */
    boolean existsByJoinCode(String joinCode);

    /** Class owning the given join code; callers still check deletion, status and whether it accepts requests. */
    Optional<Classroom> findByJoinCode(String joinCode);
}
