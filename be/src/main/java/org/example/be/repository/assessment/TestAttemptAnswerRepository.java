package org.example.be.repository.assessment;

import org.example.be.entity.assessment.TestAttemptAnswer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface TestAttemptAnswerRepository extends JpaRepository<TestAttemptAnswer, Long> {

    /** Answers of one attempt. */
    List<TestAttemptAnswer> findByAttemptId(Long attemptId);

    /** Answers of several attempts. */
    List<TestAttemptAnswer> findByAttemptIdIn(Collection<Long> attemptIds);

    /** Answers to the given test questions (any attempt). */
    List<TestAttemptAnswer> findByTestQuestionIdIn(Collection<Long> testQuestionIds);

    /** The answer of an attempt to one test question. */
    Optional<TestAttemptAnswer> findByAttemptIdAndTestQuestionId(Long attemptId, Long testQuestionId);
}
