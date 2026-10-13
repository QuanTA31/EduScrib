package org.example.be.repository.assessment;

import org.example.be.entity.assessment.QuestionChoice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Set;

public interface QuestionChoiceRepository extends JpaRepository<QuestionChoice, Long> {

    /** Choices of the given questions in display order. */
    List<QuestionChoice> findByQuestionIdInOrderByDisplayOrder(Collection<Long> questionIds);

    /** Ids among the given questions that have a correct choice (answer key set). */
    @Query("select distinct c.questionId from QuestionChoice c where c.questionId in :questionIds and c.correct = true")
    Set<Long> findAnsweredQuestionIds(Collection<Long> questionIds);

    /** Deletes the choices of a question before they are replaced. */
    @Modifying(flushAutomatically = true)
    @Query("delete from QuestionChoice c where c.questionId = :questionId")
    int deleteByQuestionId(Long questionId);
}
