package org.example.be.entity.grading;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/** A teacher's saved grade book structure (V8), applied to new classes instead of copying another class. */
@Getter
@Setter
@Entity
@Table(schema = "learning", name = "grade_structure_templates")
public class GradeStructureTemplate extends BaseEntity {

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "template_name", nullable = false, length = 100)
    private String templateName;

    /** JSON of GradingDtos.GradeStructure. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private String structure;

    @Column(name = "deleted_at")
    private Instant deletedAt;
}
