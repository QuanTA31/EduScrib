package org.example.be.entity.material;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.Instant;

@Getter
@Setter
@Entity
@Table(schema = "learning", name = "material_folders")
public class MaterialFolder extends BaseEntity {

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "parent_folder_id")
    private Long parentFolderId;

    @Column(name = "folder_name", nullable = false, length = 150)
    private String folderName;

    @Column(name = "deleted_at")
    private Instant deletedAt;
}
