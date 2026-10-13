package org.example.be.entity.assessment;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.Set;

@Getter
@Setter
@Entity
@Table(schema = "assessment", name = "test_attempt_answers")
public class TestAttemptAnswer extends BaseEntity {

    @Column(name = "attempt_id", nullable = false)
    private Long attemptId;

    @Column(name = "test_question_id", nullable = false)
    private Long testQuestionId;

    @ElementCollection
    @CollectionTable(schema = "assessment", name = "test_attempt_answer_choices", joinColumns = @JoinColumn(name = "answer_id"))
    @Column(name = "choice_id")
    private Set<Long> choiceIds = new LinkedHashSet<>();

    /** null until graded. */
    @Column(name = "is_correct")
    private Boolean correct;

    @Column(name = "awarded_points", precision = 6, scale = 2)
    private BigDecimal awardedPoints;
}
