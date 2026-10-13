-- V5: features shown on the Stitch screens (2026-10-01, see docs/screen-gap-review.md)
--  * A1  room / place of a class and of a session
--  * B1  per-teacher student code, B2 guardian name + phone (teacher's own contact book)
--  * C2  early-payment discount on the class tuition policy, frozen on the invoice when it is issued
--  * D1  shuffled question / choice order, D2 one test for several classes, D3 score policy, D4 answers after close
--  * D5  grade level and source of a bank question
--  * E1  rounding and passing score of the final grade, E3 attendance-based component, E4 drop the lowest score
--  * G1  view / download counters of a material
--  * H1  cover image, H2 portfolio fields, H3 theme colour
--  * I2  lead converted into a student
--  * K1  student absence requests reviewed by the teacher

SET search_path TO common, identity, profile, classroom, finance, assessment, grading, material, reporting, portfolio,
  notification, subscription, administration, public_site;

-- ===== A1: location =====
ALTER TABLE classroom.classes        ADD COLUMN location VARCHAR(200);   -- e.g. "Phòng 402 · Cơ sở 1"
ALTER TABLE classroom.class_sessions ADD COLUMN location VARCHAR(200);   -- NULL = use the class location

-- ===== B1/B2: per-teacher contact book =====
ALTER TABLE profile.teacher_students
  ADD COLUMN student_code   VARCHAR(30),
  ADD COLUMN guardian_name  VARCHAR(100),
  ADD COLUMN guardian_phone VARCHAR(20);
CREATE UNIQUE INDEX ux_teacher_students_code ON profile.teacher_students (teacher_id, lower(student_code))
  WHERE student_code IS NOT NULL;
-- Existing students get HV-0001, HV-0002... per teacher in the order they joined
UPDATE profile.teacher_students ts
SET student_code = 'HV-' || lpad(x.n::text, 4, '0')
FROM (SELECT id, row_number() OVER (PARTITION BY teacher_id ORDER BY started_at, id) AS n
      FROM profile.teacher_students) x
WHERE x.id = ts.id;

-- ===== C2: early-payment discount =====
ALTER TABLE finance.class_tuition_policies
  ADD COLUMN early_discount_type  VARCHAR(20) CHECK (early_discount_type IN ('PERCENTAGE', 'FIXED_AMOUNT')),
  ADD COLUMN early_discount_value BIGINT      CHECK (early_discount_value > 0),   -- percent / VND
  ADD COLUMN early_discount_days  INT         CHECK (early_discount_days >= 0),   -- days after the invoice is issued
  ADD CONSTRAINT ck_class_tuition_policies_early CHECK (
    (early_discount_type IS NULL) = (early_discount_value IS NULL)
    AND (early_discount_type IS NULL) = (early_discount_days IS NULL)
    AND (early_discount_type <> 'PERCENTAGE' OR early_discount_value <= 100));

ALTER TABLE finance.tuition_invoices
  ADD COLUMN early_discount_amount BIGINT NOT NULL DEFAULT 0 CHECK (early_discount_amount >= 0),
  ADD COLUMN early_discount_until  DATE;     -- paying the rest by this date (inclusive) earns the discount

-- ===== D1–D4: tests =====
ALTER TABLE assessment.tests
  ADD COLUMN shuffle_questions BOOLEAN     NOT NULL DEFAULT FALSE,
  ADD COLUMN shuffle_choices   BOOLEAN     NOT NULL DEFAULT FALSE,
  ADD COLUMN score_policy      VARCHAR(10) NOT NULL DEFAULT 'HIGHEST' CHECK (score_policy IN ('HIGHEST', 'LATEST'));
ALTER TABLE assessment.tests DROP CONSTRAINT tests_result_visibility_check;
ALTER TABLE assessment.tests ADD CONSTRAINT ck_tests_result_visibility CHECK (result_visibility IN (
  'HIDDEN', 'SCORE_ONLY', 'SCORE_AND_ANSWERS', 'AFTER_CLOSE'));   -- AFTER_CLOSE: score now, answers once closed

-- Classes a test is given to (tests.class_id stays the main class, used by the gradebook export)
CREATE TABLE assessment.test_class_assignments (
  test_id     BIGINT      NOT NULL REFERENCES assessment.tests (id) ON DELETE CASCADE,
  class_id    BIGINT      NOT NULL REFERENCES classroom.classes (id),
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  PRIMARY KEY (test_id, class_id)
);
CREATE INDEX ix_test_class_assignments_class ON assessment.test_class_assignments (class_id);
INSERT INTO assessment.test_class_assignments (test_id, class_id)
SELECT id, class_id FROM assessment.tests WHERE class_id IS NOT NULL;

-- ===== D5: question bank =====
ALTER TABLE assessment.questions
  ADD COLUMN grade_level     VARCHAR(50),
  ADD COLUMN question_source VARCHAR(200);   -- e.g. "Đề minh họa BGD 2025"

-- ===== E1, E3, E4: grade book =====
ALTER TABLE grading.grade_components
  ADD COLUMN source_type VARCHAR(20) NOT NULL DEFAULT 'MANUAL' CHECK (source_type IN ('MANUAL', 'ATTENDANCE')),
  ADD COLUMN drop_lowest BOOLEAN     NOT NULL DEFAULT FALSE;   -- ignore the lowest score when 2+ scores exist

ALTER TABLE grading.class_grade_settings
  ADD COLUMN decimal_places SMALLINT     NOT NULL DEFAULT 2 CHECK (decimal_places BETWEEN 0 AND 2),
  ADD COLUMN passing_score  NUMERIC(4,2) CHECK (passing_score BETWEEN 0 AND 10);

-- ATTENDANCE components: 10 × (present + late) / sessions marked, excused absences not counted.
-- MANUAL components: average of the scores, without the lowest one when drop_lowest and 2+ scores.
CREATE OR REPLACE VIEW grading.enrollment_grade_component_scores_view AS
SELECT gc.id AS component_id, gc.teacher_id, gc.class_id,
       e.id  AS enrollment_id, e.student_id,
       gc.component_name, gc.weight_percent, gc.display_order, gc.is_published,
       CASE WHEN gc.source_type = 'ATTENDANCE' THEN att.marked ELSE manual.item_count END        AS item_count,
       CASE WHEN gc.source_type = 'ATTENDANCE' THEN att.marked ELSE manual.scored_item_count END AS scored_item_count,
       CASE WHEN gc.source_type = 'ATTENDANCE'
              THEN CASE WHEN att.marked > 0 THEN round(10.0 * att.attended / att.marked, 6) END
            WHEN gc.drop_lowest AND manual.scored_item_count >= 2
              THEN (manual.score_sum - manual.score_min) / (manual.scored_item_count - 1)
            ELSE manual.score_avg END                                                         AS component_average,
       CASE WHEN gc.source_type = 'ATTENDANCE' THEN att.marked > 0
            ELSE (manual.item_count > 0 AND manual.scored_item_count = manual.item_count) END AS is_complete
FROM grading.grade_components gc
JOIN classroom.class_enrollments e ON e.class_id = gc.class_id AND e.deleted_at IS NULL
LEFT JOIN LATERAL (
  SELECT count(gi.id) AS item_count, count(s.score) AS scored_item_count, avg(s.score) AS score_avg,
         sum(s.score) AS score_sum, min(s.score) AS score_min
  FROM grading.grade_items gi
  LEFT JOIN grading.grade_item_scores s ON s.grade_item_id = gi.id AND s.enrollment_id = e.id
  WHERE gi.component_id = gc.id AND gi.deleted_at IS NULL
) manual ON TRUE
LEFT JOIN LATERAL (
  SELECT count(*) FILTER (WHERE a.attendance_status <> 'ABSENT_EXCUSED')         AS marked,
         count(*) FILTER (WHERE a.attendance_status IN ('PRESENT', 'LATE'))      AS attended
  FROM classroom.session_attendances a
  JOIN classroom.class_sessions cs ON cs.id = a.session_id
  WHERE a.enrollment_id = e.id AND cs.session_status <> 'CANCELLED' AND cs.deleted_at IS NULL
) att ON TRUE
WHERE gc.deleted_at IS NULL;

-- Final score rounded to the class setting (default 2 decimals)
CREATE OR REPLACE VIEW grading.enrollment_final_grades_view AS
SELECT cs.teacher_id, cs.class_id, cs.enrollment_id, cs.student_id,
       sum(cs.weight_percent)  AS total_weight_percent,
       bool_and(cs.is_complete) AS all_components_complete,
       CASE WHEN bool_and(cs.is_complete) AND sum(cs.weight_percent) = 100
            THEN round(sum(cs.component_average * cs.weight_percent) / 100, coalesce(settings.decimal_places, 2)) END
         AS final_score,
       coalesce(settings.is_final_grade_published, FALSE) AS is_final_grade_published
FROM grading.enrollment_grade_component_scores_view cs
LEFT JOIN grading.class_grade_settings settings ON settings.class_id = cs.class_id
GROUP BY cs.teacher_id, cs.class_id, cs.enrollment_id, cs.student_id, settings.is_final_grade_published,
         settings.decimal_places;

-- ===== G1: material counters =====
ALTER TABLE material.materials
  ADD COLUMN view_count     INT NOT NULL DEFAULT 0 CHECK (view_count >= 0),       -- students opening the material
  ADD COLUMN download_count INT NOT NULL DEFAULT 0 CHECK (download_count >= 0);  -- students downloading the file

-- ===== H1–H3: portfolio =====
ALTER TABLE common.stored_files DROP CONSTRAINT stored_files_file_purpose_check;
ALTER TABLE common.stored_files ADD CONSTRAINT ck_stored_files_purpose CHECK (file_purpose IN (
  'TEACHER_AVATAR', 'TEACHER_COVER', 'MATERIAL', 'RECEIPT_PDF', 'REPORT_TEMPLATE',
  'REPORT_OUTPUT', 'MONTHLY_REPORT_PDF', 'FEEDBACK_SCREENSHOT'));

ALTER TABLE profile.teacher_profiles
  ADD COLUMN cover_file_id        BIGINT       REFERENCES common.stored_files (id),
  ADD COLUMN honorific            VARCHAR(30),                 -- "Thầy", "Cô", "ThS."...
  ADD COLUMN slogan               VARCHAR(200),                -- also printed on monthly reports
  ADD COLUMN years_of_experience  SMALLINT     CHECK (years_of_experience BETWEEN 0 AND 80),
  ADD COLUMN facebook_url         VARCHAR(300),
  ADD COLUMN youtube_url          VARCHAR(300),
  ADD COLUMN website_url          VARCHAR(300),
  ADD COLUMN theme_color          VARCHAR(20)  NOT NULL DEFAULT 'INDIGO'
                                  CHECK (theme_color IN ('INDIGO', 'PURPLE', 'TERRACOTTA', 'MIDNIGHT'));

-- New columns are appended so dependent views keep working
CREATE OR REPLACE VIEW public_site.public_teacher_profiles_view AS
SELECT tp.user_id            AS teacher_id,
       tp.public_slug,
       tp.full_name,
       tp.headline,
       tp.biography,
       avatar.storage_key    AS avatar_storage_key,
       tp.honorific,
       tp.slogan,
       tp.years_of_experience,
       tp.facebook_url,
       tp.youtube_url,
       tp.website_url,
       tp.theme_color,
       avatar.id IS NOT NULL AS has_avatar,
       cover.id IS NOT NULL  AS has_cover
FROM profile.teacher_profiles tp
JOIN identity.users u ON u.id = tp.user_id
LEFT JOIN common.stored_files avatar ON avatar.id = tp.avatar_file_id AND avatar.deleted_at IS NULL
LEFT JOIN common.stored_files cover  ON cover.id = tp.cover_file_id AND cover.deleted_at IS NULL
WHERE tp.is_profile_public
  AND u.account_status = 'ACTIVE'
  AND u.deleted_at IS NULL;

-- ===== I2: lead → student =====
ALTER TABLE portfolio.enrollment_leads
  ADD COLUMN converted_student_id BIGINT REFERENCES profile.students (id);

-- ===== K1: absence requests =====
CREATE TABLE classroom.absence_requests (
  id                    BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY,
  teacher_id            BIGINT       NOT NULL,
  class_id              BIGINT       NOT NULL,
  session_id            BIGINT       NOT NULL,
  enrollment_id         BIGINT       NOT NULL,
  reason                VARCHAR(500) NOT NULL,
  request_status        VARCHAR(20)  NOT NULL DEFAULT 'PENDING'
                        CHECK (request_status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
  review_note           VARCHAR(500),
  reviewed_at           TIMESTAMPTZ,
  reviewed_by_user_id   BIGINT       REFERENCES identity.users (id),
  created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
  updated_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
  FOREIGN KEY (class_id, teacher_id)    REFERENCES classroom.classes (id, teacher_id),
  FOREIGN KEY (session_id, class_id)    REFERENCES classroom.class_sessions (id, class_id),
  FOREIGN KEY (enrollment_id, class_id) REFERENCES classroom.class_enrollments (id, class_id)
);
CREATE UNIQUE INDEX ux_absence_requests_pending ON classroom.absence_requests (session_id, enrollment_id)
  WHERE request_status = 'PENDING';
CREATE INDEX ix_absence_requests_teacher_status ON classroom.absence_requests (teacher_id, request_status, created_at DESC);
CREATE INDEX ix_absence_requests_enrollment     ON classroom.absence_requests (enrollment_id, created_at DESC);
CREATE TRIGGER trg_absence_requests_set_updated_at BEFORE UPDATE ON classroom.absence_requests
  FOR EACH ROW EXECUTE FUNCTION common.set_updated_at();
