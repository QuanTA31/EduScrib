package org.example.be.repository.user;

import org.example.be.entity.user.TeacherStudent;
import org.example.be.entity.user.TeacherStudentStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TeacherStudentRepository extends JpaRepository<TeacherStudent, Long> {

    /** The teacher–student link, if the student belongs to the teacher. */
    Optional<TeacherStudent> findByTeacherIdAndStudentId(Long teacherId, Long studentId);

    /** Whether the student is linked to the teacher. */
    boolean existsByTeacherIdAndStudentId(Long teacherId, Long studentId);

    /** All students linked to a teacher, newest link first. */
    List<TeacherStudent> findByTeacherIdOrderByCreatedAtDesc(Long teacherId);

    /** Every teacher link of a student (a student may study with several teachers). */
    List<TeacherStudent> findByStudentId(Long studentId);

    /** Counts the teacher's student links with the given status (plan limit check). */
    long countByTeacherIdAndRelationshipStatus(Long teacherId, TeacherStudentStatus status);
}
