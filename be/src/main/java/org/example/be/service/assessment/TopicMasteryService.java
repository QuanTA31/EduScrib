package org.example.be.service.assessment;

import lombok.RequiredArgsConstructor;
import org.example.be.dto.assessment.AssessmentDtos.TopicMastery;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

/**
 * Rule-based strength (no AI) per question-bank partition (the partition directly holding each question): share of
 * points earned on graded answers in one teacher's tests, at least 3 answers per partition. Below 50% = Yếu, 50–79% =
 * Trung bình, from 80% = Tốt.
 */
@Service
@RequiredArgsConstructor
public class TopicMasteryService {

    private static final int MIN_ANSWERS = 3;

    private final JdbcClient jdbc;

    /**
     * Per-partition mastery of a student in one teacher's graded tests submitted before {@code until}: answered/correct
     * counts and earned-points percent (Yếu < 50%, Trung bình < 80%, Tốt), weakest first; partitions with too few answers
     * are skipped.
     */
    @Transactional(readOnly = true)
    public List<TopicMastery> forStudent(Long teacherId, Long studentId, Instant until) {
        return jdbc.sql("""
                        select t.id as topic_id, t.topic_name, count(*) as answered,
                               count(*) filter (where ans.is_correct) as correct,
                               sum(ans.awarded_points) as earned, sum(tq.points) as possible
                        from assessment.test_attempt_answers ans
                        join assessment.test_attempts a on a.id = ans.attempt_id and a.attempt_status = 'GRADED'
                        join assessment.tests te on te.id = a.test_id and te.teacher_id = ?
                        join assessment.test_questions tq on tq.id = ans.test_question_id
                        join assessment.questions q on q.id = tq.question_id
                        join assessment.question_topics t on t.id = q.partition_id and t.deleted_at is null
                        where (a.student_id = ? or (a.student_id is null and a.matched_student_id = ?))
                          and a.submitted_at < ? and ans.awarded_points is not null
                        group by t.id, t.topic_name
                        having count(*) >= ?
                        order by sum(ans.awarded_points) / nullif(sum(tq.points), 0)
                        """)
                .params(teacherId, studentId, studentId, Timestamp.from(until), MIN_ANSWERS)
                .query((rs, i) -> {
                    double possible = rs.getDouble("possible");
                    int percent = possible == 0 ? 0 : (int) Math.round(rs.getDouble("earned") * 100 / possible);
                    return new TopicMastery(rs.getLong("topic_id"), rs.getString("topic_name"), rs.getLong("answered"),
                            rs.getLong("correct"), percent, percent < 50 ? "Yếu" : percent < 80 ? "Trung bình" : "Tốt");
                }).list();
    }
}
