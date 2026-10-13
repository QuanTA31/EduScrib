-- Grading period of a grade component ("kỳ chấm điểm"): a teacher-chosen day/week/month/quarter/year or a free
-- course range. Reports pick components by period; NONE = no period (default for existing components).
ALTER TABLE grading.grade_components
  ADD COLUMN period_type  VARCHAR(10) NOT NULL DEFAULT 'NONE'
      CHECK (period_type IN ('NONE', 'DAY', 'WEEK', 'MONTH', 'QUARTER', 'YEAR', 'COURSE')),
  ADD COLUMN period_start DATE,
  ADD COLUMN period_end   DATE;

ALTER TABLE grading.grade_components
  ADD CONSTRAINT ck_grade_components_period CHECK (
    (period_type = 'NONE' AND period_start IS NULL AND period_end IS NULL)
    OR (period_type <> 'NONE' AND period_start IS NOT NULL AND period_end IS NOT NULL AND period_end >= period_start));
