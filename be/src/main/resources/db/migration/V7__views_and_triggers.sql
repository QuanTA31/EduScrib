-- Views (public teacher page, pricing, invoice balances, grade book, usage counters, current plan) and the
-- updated_at trigger on every table that has an updated_at column.
-- Baseline 2026-10-13, squashed from V1–V17 (never edit after it has run; add V9+ instead).
-- The trigger loop below runs once: a table added by a later migration must create its own
-- trg_<table>_set_updated_at trigger (EXECUTE FUNCTION platform.set_updated_at()).

-- ===== Public teacher page /t/:slug (identity, classroom) =====
CREATE VIEW identity.public_teacher_profiles_view AS
SELECT tp.user_id            AS teacher_id,       -- for joins only; API returns the slug, never this id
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
FROM identity.teacher_profiles tp
JOIN identity.users u ON u.id = tp.user_id
LEFT JOIN platform.stored_files avatar ON avatar.id = tp.avatar_file_id AND avatar.deleted_at IS NULL
LEFT JOIN platform.stored_files cover  ON cover.id = tp.cover_file_id AND cover.deleted_at IS NULL
WHERE tp.is_profile_public
  AND u.account_status = 'ACTIVE'
  AND u.deleted_at IS NULL;

-- Experience section
CREATE VIEW identity.public_teacher_experiences_view AS
SELECT p.public_slug,
       e.title, e.organization, e.start_year, e.end_year, e.description, e.display_order
FROM identity.teacher_experiences e
JOIN identity.public_teacher_profiles_view p ON p.teacher_id = e.teacher_id;

-- Open classes with weekly timetable, seats left and (optional) fee
CREATE VIEW classroom.public_teacher_open_classes_view AS
SELECT c.id                   AS class_id,        -- used by the lead form
       p.public_slug          AS teacher_slug,
       c.class_name,
       s.subject_name,
       c.grade_level,
       c.public_description,
       c.start_date,
       c.end_date,
       c.capacity,
       c.capacity - enrolled.active_student_count AS seats_remaining,
       CASE WHEN c.shows_fee_publicly THEN policy.fee_model  END AS fee_model,
       CASE WHEN c.shows_fee_publicly THEN policy.fee_amount END AS fee_amount,
       timetable.weekly_schedule                                   -- [{dayOfWeek, startTime, endTime}]
FROM classroom.classes c
JOIN identity.public_teacher_profiles_view p ON p.teacher_id = c.teacher_id
LEFT JOIN classroom.subjects s ON s.id = c.subject_id
LEFT JOIN LATERAL (
  SELECT count(*) AS active_student_count
  FROM classroom.class_enrollments e
  WHERE e.class_id = c.id AND e.enrollment_status = 'ACTIVE' AND e.deleted_at IS NULL
) enrolled ON TRUE
LEFT JOIN LATERAL (
  SELECT tpol.fee_model, tpol.fee_amount
  FROM finance.class_tuition_policies tpol
  WHERE tpol.class_id = c.id
    AND tpol.effective_from <= (now() AT TIME ZONE c.timezone)::date
    AND (tpol.effective_until IS NULL OR tpol.effective_until >= (now() AT TIME ZONE c.timezone)::date)
  ORDER BY tpol.effective_from DESC
  LIMIT 1
) policy ON TRUE
LEFT JOIN LATERAL (
  SELECT jsonb_agg(jsonb_build_object('dayOfWeek', w.day_of_week, 'startTime', w.start_time, 'endTime', w.end_time)
                   ORDER BY w.day_of_week, w.start_time) AS weekly_schedule
  FROM classroom.class_weekly_schedules w
  WHERE w.class_id = c.id
    AND w.effective_from <= (now() AT TIME ZONE c.timezone)::date
    AND (w.effective_until IS NULL OR w.effective_until >= (now() AT TIME ZONE c.timezone)::date)
) timetable ON TRUE
WHERE c.is_listed_publicly
  AND c.class_status = 'ACTIVE'
  AND c.deleted_at IS NULL;

-- ===== Pricing page: current price per cycle + limits + enabled features =====
CREATE VIEW subscription.public_subscription_plans_view AS
SELECT sp.plan_code,
       sp.plan_name,
       sp.plan_description,
       sp.display_order,
       monthly.price_amount AS monthly_price,          -- NULL while prices are not set yet
       yearly.price_amount  AS yearly_price,
       coalesce(limits.plan_limits, '{}'::jsonb)      AS plan_limits,       -- {"MAX_ACTIVE_STUDENTS": 15, ...}; null value = unlimited
       coalesce(features.enabled_features, '[]'::jsonb) AS enabled_features
FROM subscription.subscription_plans sp
LEFT JOIN LATERAL (
  SELECT pr.price_amount FROM subscription.subscription_plan_prices pr
  WHERE pr.plan_id = sp.id AND pr.billing_cycle = 'MONTHLY' AND pr.cancelled_at IS NULL AND pr.effective_from <= now()
  ORDER BY pr.effective_from DESC LIMIT 1
) monthly ON TRUE
LEFT JOIN LATERAL (
  SELECT pr.price_amount FROM subscription.subscription_plan_prices pr
  WHERE pr.plan_id = sp.id AND pr.billing_cycle = 'YEARLY' AND pr.cancelled_at IS NULL AND pr.effective_from <= now()
  ORDER BY pr.effective_from DESC LIMIT 1
) yearly ON TRUE
LEFT JOIN LATERAL (
  SELECT jsonb_object_agg(l.limit_code, l.limit_value) AS plan_limits
  FROM subscription.subscription_plan_limits l WHERE l.plan_id = sp.id
) limits ON TRUE
LEFT JOIN LATERAL (
  SELECT jsonb_agg(f.feature_code ORDER BY f.feature_code) AS enabled_features
  FROM subscription.subscription_plan_features f WHERE f.plan_id = sp.id AND f.is_enabled
) features ON TRUE
WHERE sp.is_active AND sp.is_publicly_listed;

-- ===== Paid / remaining / overdue per invoice (OVERDUE is never stored) =====
CREATE VIEW finance.tuition_invoice_balances_view AS
SELECT i.id AS invoice_id, i.teacher_id, i.class_id, i.enrollment_id, i.student_id,
       i.invoice_number, i.invoice_status, i.billing_period_start, i.billing_period_end,
       i.total_amount,
       coalesce(paid.paid_amount, 0)                  AS paid_amount,
       i.total_amount - coalesce(paid.paid_amount, 0) AS remaining_amount,
       i.due_date,
       (i.invoice_status IN ('ISSUED', 'PARTIALLY_PAID')
        AND i.due_date < (now() AT TIME ZONE 'Asia/Ho_Chi_Minh')::date) AS is_overdue
FROM finance.tuition_invoices i
LEFT JOIN LATERAL (
  SELECT sum(p.amount) AS paid_amount FROM finance.tuition_payments p
  WHERE p.invoice_id = i.id AND p.voided_at IS NULL
) paid ON TRUE;

-- ===== Grade book (learning) =====
-- ATTENDANCE components: 10 × (present + late) / sessions marked, excused absences not counted.
-- MANUAL components: average of the scores, without the lowest one when drop_lowest and 2+ scores.
CREATE VIEW learning.enrollment_grade_component_scores_view AS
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
FROM learning.grade_components gc
JOIN classroom.class_enrollments e ON e.class_id = gc.class_id AND e.deleted_at IS NULL
LEFT JOIN LATERAL (
  SELECT count(gi.id) AS item_count, count(s.score) AS scored_item_count, avg(s.score) AS score_avg,
         sum(s.score) AS score_sum, min(s.score) AS score_min
  FROM learning.grade_items gi
  LEFT JOIN learning.grade_item_scores s ON s.grade_item_id = gi.id AND s.enrollment_id = e.id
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

-- Final score: only when weights total 100% and every component is complete; rounded to the class setting
CREATE VIEW learning.enrollment_final_grades_view AS
SELECT cs.teacher_id, cs.class_id, cs.enrollment_id, cs.student_id,
       sum(cs.weight_percent)  AS total_weight_percent,
       bool_and(cs.is_complete) AS all_components_complete,
       CASE WHEN bool_and(cs.is_complete) AND sum(cs.weight_percent) = 100
            THEN round(sum(cs.component_average * cs.weight_percent) / 100, coalesce(settings.decimal_places, 2)) END
         AS final_score,
       coalesce(settings.is_final_grade_published, FALSE) AS is_final_grade_published
FROM learning.enrollment_grade_component_scores_view cs
LEFT JOIN learning.class_grade_settings settings ON settings.class_id = cs.class_id
GROUP BY cs.teacher_id, cs.class_id, cs.enrollment_id, cs.student_id, settings.is_final_grade_published,
         settings.decimal_places;

-- What a student may see: component names/weights always; scores only when published; the final score only when
-- it is published AND every component of the class is published (a hidden component could be computed back)
CREATE VIEW learning.student_visible_grades_view AS
SELECT cs.student_id, cs.teacher_id, cs.class_id, cs.enrollment_id,
       cs.component_id, cs.component_name, cs.weight_percent, cs.display_order, cs.is_published,
       CASE WHEN cs.is_published THEN round(cs.component_average, 2) END AS component_average,
       CASE WHEN cs.is_published THEN (
         SELECT jsonb_agg(jsonb_build_object('itemName', gi.item_name, 'score', s.score) ORDER BY gi.display_order)
         FROM learning.grade_items gi
         LEFT JOIN learning.grade_item_scores s ON s.grade_item_id = gi.id AND s.enrollment_id = cs.enrollment_id
         WHERE gi.component_id = cs.component_id AND gi.deleted_at IS NULL
       ) END AS item_scores,
       CASE WHEN fg.is_final_grade_published
             AND NOT EXISTS (SELECT 1 FROM learning.grade_components gc
                             WHERE gc.class_id = cs.class_id AND gc.deleted_at IS NULL AND NOT gc.is_published)
            THEN fg.final_score END AS published_final_score
FROM learning.enrollment_grade_component_scores_view cs
JOIN learning.enrollment_final_grades_view fg ON fg.enrollment_id = cs.enrollment_id;

-- ===== Subscription =====
-- Current usage per teacher, compared against subscription_plan_limits (receipts = payments with a receipt number,
-- voided payments included)
CREATE VIEW subscription.teacher_usage_counters_view AS
SELECT tp.user_id AS teacher_id,
       (SELECT count(*) FROM identity.teacher_students ts
         WHERE ts.teacher_id = tp.user_id AND ts.relationship_status = 'ACTIVE') AS active_student_count,  -- includes account-less students
       (SELECT count(*) FROM classroom.classes c
         WHERE c.teacher_id = tp.user_id AND c.class_status IN ('ACTIVE', 'PAUSED') AND c.deleted_at IS NULL) AS open_class_count,
       tp.storage_used_bytes,
       (SELECT count(*) FROM finance.tuition_payments p
         WHERE p.teacher_id = tp.user_id
           AND p.receipt_issued_at >= date_trunc('month', now() AT TIME ZONE 'Asia/Ho_Chi_Minh') AT TIME ZONE 'Asia/Ho_Chi_Minh') AS receipts_this_month,
       (SELECT count(*) FROM learning.report_templates rt
         WHERE rt.teacher_id = tp.user_id AND rt.deleted_at IS NULL) AS report_template_count
FROM identity.teacher_profiles tp;

-- Teacher's current plan (service falls back to the default plan when no row); a subscription whose paid period
-- has ended no longer counts (do not wait for the 07:30 job)
CREATE VIEW subscription.teacher_current_subscriptions_view AS
SELECT ts.teacher_id, ts.id AS subscription_id, sp.plan_code, sp.plan_name,
       ts.billing_cycle, ts.locked_price_amount, ts.subscription_status,
       ts.current_period_start, ts.current_period_end, ts.is_founder_pricing
FROM subscription.teacher_subscriptions ts
JOIN subscription.subscription_plans sp ON sp.id = ts.plan_id
WHERE ts.subscription_status IN ('TRIAL', 'ACTIVE')
  AND (ts.current_period_end IS NULL OR ts.current_period_end > now());

-- -----------------------------------------------------------------------------
-- updated_at triggers for every table that has an updated_at column
-- -----------------------------------------------------------------------------
DO $$
DECLARE
  table_record RECORD;
BEGIN
  FOR table_record IN
    SELECT c.table_schema, c.table_name
    FROM information_schema.columns c
    JOIN information_schema.tables t
      ON t.table_schema = c.table_schema AND t.table_name = c.table_name AND t.table_type = 'BASE TABLE'
    WHERE c.table_schema IN ('identity', 'classroom', 'learning', 'finance', 'subscription', 'platform')
      AND c.column_name = 'updated_at'
  LOOP
    EXECUTE format(
      'CREATE TRIGGER %I BEFORE UPDATE ON %I.%I FOR EACH ROW EXECUTE FUNCTION platform.set_updated_at()',
      'trg_' || table_record.table_name || '_set_updated_at', table_record.table_schema, table_record.table_name);
  END LOOP;
END $$;
