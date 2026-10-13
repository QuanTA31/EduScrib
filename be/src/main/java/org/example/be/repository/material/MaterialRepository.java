package org.example.be.repository.material;

import org.example.be.entity.material.Material;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MaterialRepository extends JpaRepository<Material, Long> {

    /** Teacher's active materials, newest first. */
    List<Material> findByTeacherIdAndDeletedAtIsNullOrderByCreatedAtDesc(Long teacherId);

    /** Material by id scoped to the owning teacher (tenant check). */
    Optional<Material> findByIdAndTeacherIdAndDeletedAtIsNull(Long id, Long teacherId);

    /** Whether the folder contains active materials. */
    boolean existsByFolderIdAndDeletedAtIsNull(Long folderId);

    /** Active materials by ids. */
    List<Material> findByIdInAndDeletedAtIsNull(Collection<Long> ids);

    /** Active materials shared with any of the classes or directly with the student, newest first. */
    @Query("""
            select distinct m from Material m left join m.sharedClassIds c left join m.sharedStudentIds s
            where m.deletedAt is null and (c in :classIds or s = :studentId)
            order by m.createdAt desc
            """)
    List<Material> findVisibleToStudent(Collection<Long> classIds, Long studentId);
}
