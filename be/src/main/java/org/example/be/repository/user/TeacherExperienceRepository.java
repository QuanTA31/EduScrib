package org.example.be.repository.user;

import org.example.be.entity.user.TeacherExperience;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TeacherExperienceRepository extends JpaRepository<TeacherExperience, Long> {

    /** Teacher's experiences in display order. */
    List<TeacherExperience> findByTeacherIdOrderByDisplayOrderAscIdAsc(Long teacherId);

    /** Experience by id scoped to the owning teacher (tenant check). */
    Optional<TeacherExperience> findByIdAndTeacherId(Long id, Long teacherId);
}
