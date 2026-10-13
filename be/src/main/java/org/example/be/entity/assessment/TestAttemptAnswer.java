package org.example.be.entity.assessment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.math.BigDecimal;

@Getter
@Setter
@Entity
@Table(schema = "learning", name = "test_attempt_answers")
public class TestAttemptAnswer extends BaseEntity {

    @Column(name = "attempt_id", nullable = false)
    private Long attemptId;

    @Column(name = "test_question_id", nullable = false)
    private Long testQuestionId;

    /** The single chosen option (questions are single choice only); null = not answered. */
    @Column(name = "selected_choice_id")
    private Long selectedChoiceId;

    /** null until graded. */
    @Column(name = "is_correct")
    private Boolean correct;

    @Column(name = "awarded_points", precision = 6, scale = 2)
    private BigDecimal awardedPoints;
}
