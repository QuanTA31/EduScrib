package org.example.be.entity.assessment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

/**
 * Random pick row of a test: {@code questionCount} questions of a partition (and its sub-partitions when
 * {@code includeChildren}), at one difficulty or any difficulty when null.
 */
@Getter
@Setter
@Entity
@Table(schema = "assessment", name = "test_generation_rules")
public class TestGenerationRule extends BaseEntity {

    @Column(name = "test_id", nullable = false)
    private Long testId;

    /** Partition id (column kept from the former topic matrix). */
    @Column(name = "topic_id", nullable = false)
    private Long partitionId;

    @Column(name = "difficulty_level")
    private Short difficultyLevel;

    @Column(name = "include_children", nullable = false)
    private boolean includeChildren = true;

    @Column(name = "question_count", nullable = false)
    private int questionCount;
}
