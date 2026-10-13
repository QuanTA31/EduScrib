package org.example.be.service.assessment;

import lombok.RequiredArgsConstructor;
import org.example.be.dto.assessment.AssessmentDtos.ChoiceResponse;
import org.example.be.dto.assessment.AssessmentDtos.QuestionResponse;
import org.example.be.dto.assessment.AssessmentDtos.QuestionUsage;
import org.example.be.entity.assessment.Question;
import org.example.be.entity.assessment.QuestionChoice;
import org.example.be.repository.assessment.QuestionChoiceRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Builds question responses in batches (choices, partition path, subject name, usage). */
@Component
@RequiredArgsConstructor
public class QuestionMapper {

    private final QuestionChoiceRepository choiceRepository;
    private final QuestionPartitionService partitionService;
    private final JdbcClient jdbc;

    /** Choices of many questions in one query: question id → choices in display order. */
    public Map<Long, List<QuestionChoice>> choices(Collection<Long> questionIds) {
        if (questionIds.isEmpty()) {
            return Map.of();
        }
        return choiceRepository.findByQuestionIdInOrderByDisplayOrder(questionIds).stream()
                .collect(Collectors.groupingBy(QuestionChoice::getQuestionId));
    }

    /**
     * Maps questions (all of one teacher) to full DTOs including the correct answer, partition path, inherited subject
     * and usage in tests — teacher views only.
     */
    public List<QuestionResponse> toResponses(List<Question> questions) {
        if (questions.isEmpty()) {
            return List.of();
        }
        List<Long> ids = questions.stream().map(Question::getId).toList();
        Map<Long, List<QuestionChoice>> choices = choices(ids);
        PartitionTree tree = partitionService.tree(questions.getFirst().getTeacherId());
        Map<Long, QuestionUsage> usage = usage(ids);
        return questions.stream().map(q -> {
            List<QuestionChoice> own = choices.getOrDefault(q.getId(), List.of());
            Long partitionId = tree.contains(q.getPartitionId()) ? q.getPartitionId() : null;
            return new QuestionResponse(q.getId(), q.getQuestionContent(), q.getDifficultyLevel(), partitionId,
                    tree.path(partitionId), tree.subjectName(partitionId), q.getExplanation(),
                    own.stream().map(c -> new ChoiceResponse(c.getId(), c.getChoiceContent(), c.isCorrect())).toList(),
                    own.stream().anyMatch(QuestionChoice::isCorrect), usage.containsKey(q.getId()), q.getGradeLevel(),
                    q.getQuestionSource(), usage.getOrDefault(q.getId(), new QuestionUsage(0, 0, 0, null)));
        }).toList();
    }

    /**
     * questionId → usage for questions that appear in at least one test: number of tests, graded answers and correct
     * answers.
     */
    private Map<Long, QuestionUsage> usage(List<Long> ids) {
        Map<Long, QuestionUsage> result = new HashMap<>();
        jdbc.sql("""
                        select tq.question_id, count(distinct tq.test_id) as tests,
                               count(ans.id) filter (where ans.is_correct is not null) as answered,
                               count(ans.id) filter (where ans.is_correct) as correct
                        from assessment.test_questions tq
                        left join assessment.test_attempt_answers ans on ans.test_question_id = tq.id
                        where tq.question_id in (:ids)
                        group by tq.question_id
                        """).param("ids", ids)
                .query(rs -> {
                    long answered = rs.getLong("answered");
                    long correct = rs.getLong("correct");
                    result.put(rs.getLong("question_id"), new QuestionUsage(rs.getLong("tests"), answered, correct,
                            answered == 0 ? null : (int) Math.round(correct * 100.0 / answered)));
                });
        return result;
    }

    /** Same as {@link #toResponses(List)} keyed by question id. */
    public Map<Long, QuestionResponse> byId(List<Question> questions) {
        return toResponses(questions).stream().collect(Collectors.toMap(QuestionResponse::id, Function.identity()));
    }
}
