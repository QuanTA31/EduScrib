package org.example.be.repository.material;

import org.example.be.entity.material.MaterialTag;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MaterialTagRepository extends JpaRepository<MaterialTag, Long> {

    /** Teacher's tags sorted by name. */
    List<MaterialTag> findByTeacherIdOrderByTagName(Long teacherId);

    /** Tag by id scoped to the owning teacher (tenant check). */
    Optional<MaterialTag> findByIdAndTeacherId(Long id, Long teacherId);

    /** Teacher's tag by name, case-insensitive. */
    Optional<MaterialTag> findFirstByTeacherIdAndTagNameIgnoreCase(Long teacherId, String tagName);
}
