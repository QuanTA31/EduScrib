package org.example.be.repository.assessment;

import org.example.be.entity.assessment.TestQuestion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;

public interface TestQuestionRepository extends JpaRepository<TestQuestion, Long> {

    /** Questions of a test in display order. */
    List<TestQuestion> findByTestIdOrderByDisplayOrderAscIdAsc(Long testId);

    /** Questions of several tests. */
    List<TestQuestion> findByTestIdIn(Collection<Long> testIds);

    /** Whether the bank question is already in the test. */
    boolean existsByTestIdAndQuestionId(Long testId, Long questionId);

    /** Test questions that use a bank question (any test). */
    List<TestQuestion> findByQuestionId(Long questionId);

    /** Deletes every question of a test before the list is replaced. */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @Query("delete from TestQuestion tq where tq.testId = :testId")
    int deleteByTestId(Long testId);

    /** Whether a bank question is used by any test (locks its structure). */
    @Query("select count(tq) > 0 from TestQuestion tq where tq.questionId = :questionId")
    boolean isQuestionUsed(Long questionId);
}
