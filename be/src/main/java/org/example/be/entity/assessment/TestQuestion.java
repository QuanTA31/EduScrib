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
@Table(schema = "assessment", name = "test_questions")
public class TestQuestion extends BaseEntity {

    @Column(name = "test_id", nullable = false)
    private Long testId;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @Column(nullable = false, precision = 6, scale = 2)
    private BigDecimal points;
}
