package org.example.be.entity.assessment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.Instant;

/**
 * A folder of a teacher's question bank ("phân vùng"); partitions nest via {@code parentId}. Stored in the former
 * topic table: a question's partition is also its topic for mastery reports.
 */
@Getter
@Setter
@Entity
@Table(schema = "assessment", name = "question_topics")
public class QuestionPartition extends BaseEntity {

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    /** Subject of a root partition; children inherit their ancestor's subject when null. */
    @Column(name = "subject_id")
    private Long subjectId;

    @Column(name = "parent_topic_id")
    private Long parentId;

    @Column(name = "topic_name", nullable = false, length = 150)
    private String name;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @Column(name = "deleted_at")
    private Instant deletedAt;
}
