package org.example.be.repository.material;

import org.example.be.entity.material.MaterialFolder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MaterialFolderRepository extends JpaRepository<MaterialFolder, Long> {

    /** Teacher's active folders sorted by name. */
    List<MaterialFolder> findByTeacherIdAndDeletedAtIsNullOrderByFolderName(Long teacherId);

    /** Folder by id scoped to the owning teacher (tenant check). */
    Optional<MaterialFolder> findByIdAndTeacherIdAndDeletedAtIsNull(Long id, Long teacherId);

    /** Whether the folder has active sub-folders. */
    boolean existsByParentFolderIdAndDeletedAtIsNull(Long parentFolderId);
}
