package org.example.be.repository.grading;

import org.example.be.entity.grading.GradeComponent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface GradeComponentRepository extends JpaRepository<GradeComponent, Long> {

    /** Active components of a class in display order. */
    List<GradeComponent> findByClassIdAndDeletedAtIsNullOrderByDisplayOrderAscIdAsc(Long classId);

    /** Active components of several classes in display order. */
    List<GradeComponent> findByClassIdInAndDeletedAtIsNullOrderByDisplayOrderAscIdAsc(Collection<Long> classIds);

    /** Component by id scoped to the owning teacher (tenant check). */
    Optional<GradeComponent> findByIdAndTeacherIdAndDeletedAtIsNull(Long id, Long teacherId);
}
