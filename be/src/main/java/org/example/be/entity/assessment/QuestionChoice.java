package org.example.be.entity.assessment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

@Getter
@Setter
@Entity
@Table(schema = "assessment", name = "question_choices")
public class QuestionChoice extends BaseEntity {

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    @Column(name = "choice_content", nullable = false, columnDefinition = "text")
    private String choiceContent;

    @Column(name = "is_correct", nullable = false)
    private boolean correct;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;
}
