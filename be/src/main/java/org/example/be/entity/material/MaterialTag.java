package org.example.be.entity.material;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

@Getter
@Setter
@Entity
@Table(schema = "learning", name = "material_tags")
public class MaterialTag extends BaseEntity {

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "tag_name", nullable = false, length = 50)
    private String tagName;
}
