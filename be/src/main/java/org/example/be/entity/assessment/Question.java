package org.example.be.entity.assessment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.Instant;

/**
 * Single-choice question in a teacher's own bank (never shared between teachers). It is auto-graded once one of its
 * choices is marked correct; until then it waits in the bank with a missing answer key.
 */
@Getter
@Setter
@Entity
@Table(schema = "assessment", name = "questions")
public class Question extends BaseEntity {

    /** Only single choice is supported (kept as a column for later question types). */
    public enum Type { SINGLE_CHOICE }

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    /** Partition (folder) of the bank; null = not filed yet. */
    @Column(name = "partition_id")
    private Long partitionId;

    @Enumerated(EnumType.STRING)
    @Column(name = "question_type", nullable = false, length = 30)
    private Type questionType = Type.SINGLE_CHOICE;

    /** 1 (easy) … 5 (hard). */
    @Column(name = "difficulty_level", nullable = false)
    private short difficultyLevel;

    @Column(name = "question_content", nullable = false, columnDefinition = "text")
    private String questionContent;

    @Column(columnDefinition = "text")
    private String explanation;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "grade_level", length = 50)
    private String gradeLevel;

    /** Where the question comes from, e.g. "Đề minh họa BGD 2025". */
    @Column(name = "question_source", length = 200)
    private String questionSource;
}
