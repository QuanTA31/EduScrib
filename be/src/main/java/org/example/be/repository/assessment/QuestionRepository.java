package org.example.be.repository.assessment;

import org.example.be.entity.assessment.Question;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface QuestionRepository extends JpaRepository<Question, Long> {

    /** Question by id scoped to the owning teacher (tenant check). */
    Optional<Question> findByIdAndTeacherIdAndDeletedAtIsNull(Long id, Long teacherId);

    /**
     * Teacher's question bank search, in creation order. {@code allPartitions} ignores {@code partitionIds} (which must
     * still be a non-empty list); {@code unassigned} keeps only questions without a partition; {@code missingAnswer}
     * keeps only questions without a correct choice. Keyword and source are already lower-cased with wildcards.
     */
    @Query("""
            select q from Question q
            where q.teacherId = :teacherId and q.deletedAt is null
              and (:allPartitions = true or q.partitionId in :partitionIds)
              and (:unassigned = false or q.partitionId is null)
              and (:missingAnswer = false
                   or not exists (select 1 from QuestionChoice c where c.questionId = q.id and c.correct = true))
              and (:difficulty is null or q.difficultyLevel = :difficulty)
              and (:keyword is null or lower(q.questionContent) like :keyword)
              and (:gradeLevel is null or q.gradeLevel = :gradeLevel)
              and (:source is null or lower(q.questionSource) like :source)
            order by q.id
            """)
    List<Question> search(Long teacherId, boolean allPartitions, Collection<Long> partitionIds, boolean unassigned,
                          boolean missingAnswer, Short difficulty, String keyword, String gradeLevel, String source);

    /**
     * Teacher's questions with an answer key in the given partitions, at one difficulty (null = any): the pool of the
     * random picker.
     */
    @Query("""
            select q from Question q
            where q.teacherId = :teacherId and q.deletedAt is null and q.partitionId in :partitionIds
              and (:difficulty is null or q.difficultyLevel = :difficulty)
              and exists (select 1 from QuestionChoice c where c.questionId = q.id and c.correct = true)
            """)
    List<Question> findForPick(Long teacherId, Collection<Long> partitionIds, Short difficulty);

    /** Moves every question of a partition (deleted ones included) to another partition, or out of any (null). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Question q set q.partitionId = :target where q.teacherId = :teacherId and q.partitionId = :source")
    int movePartition(Long teacherId, Long source, Long target);

    /** Questions by ids (no tenant filter — ids come from the teacher's own tests). */
    List<Question> findByIdIn(Collection<Long> ids);
}
