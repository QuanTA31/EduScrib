package org.example.be.service.assessment;

import org.example.be.entity.assessment.QuestionChoice;
import org.example.be.entity.assessment.TestAttemptAnswer;
import org.example.be.entity.assessment.TestQuestion;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Automatic grading of single-choice questions: the answer earns the question's points when exactly the correct
 * choice is selected, otherwise 0 (blank answers and questions without an answer key score 0).
 */
public final class GradingEngine {

    /** Default total of a test: points are shared equally on the 10-point scale. */
    public static final BigDecimal DEFAULT_TOTAL = BigDecimal.TEN;

    /** Static helper; not instantiable. */
    private GradingEngine() {
    }

    /** Grades one answer in place against the question's choices. */
    public static void grade(TestQuestion testQuestion, TestAttemptAnswer answer, List<QuestionChoice> choices) {
        Long correctId = choices.stream().filter(QuestionChoice::isCorrect).map(QuestionChoice::getId).findFirst().orElse(null);
        boolean correct = correctId != null && answer.getChoiceIds().size() == 1 && answer.getChoiceIds().contains(correctId);
        answer.setCorrect(correct);
        answer.setAwardedPoints(correct ? testQuestion.getPoints() : BigDecimal.ZERO);
    }

    /**
     * {@code total} split over {@code count} questions: each gets total/count rounded down to 2 decimals and the last
     * one takes the remainder, so the sum is exactly {@code total} (10 over 3 = 3.33 + 3.33 + 3.34).
     */
    public static List<BigDecimal> distribute(int count, BigDecimal total) {
        List<BigDecimal> points = new ArrayList<>();
        if (count <= 0) {
            return points;
        }
        BigDecimal each = total.divide(BigDecimal.valueOf(count), 2, RoundingMode.DOWN);
        for (int i = 0; i < count - 1; i++) {
            points.add(each);
        }
        points.add(total.subtract(each.multiply(BigDecimal.valueOf(count - 1))));
        return points;
    }

    /** Converts a score to the 10-point scale (2 decimals, capped at 10); null when the maximum is unknown or zero. */
    public static BigDecimal outOf10(BigDecimal score, BigDecimal max) {
        if (score == null || max == null || max.signum() == 0) {
            return null;
        }
        return score.multiply(BigDecimal.TEN).divide(max, 2, RoundingMode.HALF_UP).min(BigDecimal.TEN);
    }
}
