-- V7: assessment redesign (docs/assessment-redesign.md, approved 2026-10-01)
--  * question bank partitions: nested folders (reuse assessment.question_topics), one partition per question
--  * single-choice questions only (exactly one correct choice; a question may wait without an answer key)
--  * no fill-in / essay / rubric / manual grading any more
--  * random generation rules by partition (any difficulty allowed, optionally including sub-partitions)

-- ===== Partitions =====
ALTER TABLE assessment.question_topics
  ADD COLUMN display_order INT NOT NULL DEFAULT 0;

CREATE INDEX ix_question_topics_parent ON assessment.question_topics (parent_topic_id) WHERE deleted_at IS NULL;

ALTER TABLE assessment.questions
  ADD COLUMN partition_id BIGINT REFERENCES assessment.question_topics (id);

-- One partition per question: keep the first linked topic
UPDATE assessment.questions q
SET partition_id = l.topic_id
FROM (SELECT question_id, min(topic_id) AS topic_id FROM assessment.question_topic_links GROUP BY question_id) l
WHERE l.question_id = q.id;

-- Questions of topics deleted earlier are "not filed"
UPDATE assessment.questions SET partition_id = NULL
WHERE partition_id IN (SELECT id FROM assessment.question_topics WHERE deleted_at IS NOT NULL);

-- ===== Convert existing questions to single choice =====
UPDATE assessment.questions SET question_type = 'SINGLE_CHOICE' WHERE question_type = 'TRUE_FALSE';

UPDATE assessment.questions q SET question_type = 'SINGLE_CHOICE'
WHERE q.question_type = 'MULTIPLE_CHOICE'
  AND (SELECT count(*) FROM assessment.question_choices c WHERE c.question_id = q.id AND c.is_correct) = 1;

-- Questions that cannot become single choice (fill-in, essay, several correct choices) are removed with their
-- answers; attempts that contained them are re-totalled below.
CREATE TEMP TABLE v7_removed_questions ON COMMIT DROP AS
SELECT id FROM assessment.questions WHERE question_type <> 'SINGLE_CHOICE';

CREATE TEMP TABLE v7_touched_attempts ON COMMIT DROP AS
SELECT DISTINCT ans.attempt_id
FROM assessment.test_attempt_answers ans
JOIN assessment.test_questions tq ON tq.id = ans.test_question_id
WHERE tq.question_id IN (SELECT id FROM v7_removed_questions);

DELETE FROM assessment.test_attempt_answers ans
USING assessment.test_questions tq
WHERE tq.id = ans.test_question_id AND tq.question_id IN (SELECT id FROM v7_removed_questions);

DELETE FROM assessment.test_questions WHERE question_id IN (SELECT id FROM v7_removed_questions);
DELETE FROM assessment.questions WHERE id IN (SELECT id FROM v7_removed_questions);

-- Submitted attempts: no manual part any more, total = sum of awarded points, always GRADED
UPDATE assessment.test_attempts a
SET automatic_score = coalesce((SELECT sum(ans.awarded_points) FROM assessment.test_attempt_answers ans
                                WHERE ans.attempt_id = a.id), 0),
    total_score     = coalesce((SELECT sum(ans.awarded_points) FROM assessment.test_attempt_answers ans
                                WHERE ans.attempt_id = a.id), 0),
    attempt_status  = 'GRADED'
WHERE a.attempt_status IN ('SUBMITTED', 'GRADED')
  AND (a.attempt_status = 'SUBMITTED' OR a.id IN (SELECT attempt_id FROM v7_touched_attempts));

ALTER TABLE assessment.questions DROP CONSTRAINT IF EXISTS questions_question_type_check;
ALTER TABLE assessment.questions
  ADD CONSTRAINT questions_question_type_check CHECK (question_type = 'SINGLE_CHOICE');

-- Subject now lives on the partition
DROP INDEX IF EXISTS assessment.ix_questions_teacher_filters;
ALTER TABLE assessment.questions DROP COLUMN subject_id;
CREATE INDEX ix_questions_teacher_partition ON assessment.questions (teacher_id, partition_id) WHERE deleted_at IS NULL;

-- At most one correct choice per question (none = answer key not set yet)
CREATE UNIQUE INDEX uq_question_choices_one_correct ON assessment.question_choices (question_id) WHERE is_correct;

-- ===== Remove fill-in / essay / rubric / manual grading =====
DROP TABLE assessment.question_topic_links;
DROP TABLE assessment.test_attempt_rubric_scores;
DROP TABLE assessment.question_rubric_criteria;
DROP TABLE assessment.question_accepted_answers;

ALTER TABLE assessment.test_attempt_answers
  DROP COLUMN answer_text,
  DROP COLUMN teacher_feedback;

ALTER TABLE assessment.test_attempts DROP COLUMN manual_score;

-- ===== Random generation by partition =====
ALTER TABLE assessment.test_generation_rules
  ALTER COLUMN difficulty_level DROP NOT NULL,                       -- NULL = any difficulty
  ADD COLUMN include_children BOOLEAN NOT NULL DEFAULT TRUE;
