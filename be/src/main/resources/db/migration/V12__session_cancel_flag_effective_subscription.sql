-- F1: sessions cancelled because the class was paused/ended (restored when the class is re-opened)
ALTER TABLE classroom.class_sessions
  ADD COLUMN cancelled_by_class_status BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE classroom.class_sessions
SET cancelled_by_class_status = TRUE
WHERE session_status = 'CANCELLED'
  AND cancellation_reason IN ('Lớp tạm dừng', 'Lớp đã kết thúc');

-- Repair classes already re-opened before this fix: restore their future sessions cancelled by the class status,
-- only when the weekly slot is still in effect on that date (extra/makeup sessions have no slot)
UPDATE classroom.class_sessions cs
SET session_status = 'SCHEDULED', cancellation_reason = NULL, cancelled_at = NULL, cancelled_by_class_status = FALSE
FROM classroom.classes c
WHERE c.id = cs.class_id
  AND c.class_status = 'ACTIVE' AND c.deleted_at IS NULL
  AND cs.cancelled_by_class_status AND cs.deleted_at IS NULL
  AND cs.starts_at > now()
  AND (c.end_date IS NULL OR (cs.starts_at AT TIME ZONE c.timezone)::date <= c.end_date)
  AND (cs.weekly_schedule_id IS NULL OR EXISTS (
        SELECT 1 FROM classroom.class_weekly_schedules w
        WHERE w.id = cs.weekly_schedule_id
          AND w.effective_from <= (cs.starts_at AT TIME ZONE c.timezone)::date
          AND (w.effective_until IS NULL OR w.effective_until >= (cs.starts_at AT TIME ZONE c.timezone)::date)));

-- F7: a subscription whose paid period has ended no longer counts as the current plan (do not wait for the 07:30 job)
CREATE OR REPLACE VIEW subscription.teacher_current_subscriptions_view AS
SELECT ts.teacher_id, ts.id AS subscription_id, sp.plan_code, sp.plan_name,
       ts.billing_cycle, ts.locked_price_amount, ts.subscription_status,
       ts.current_period_start, ts.current_period_end, ts.is_founder_pricing
FROM subscription.teacher_subscriptions ts
JOIN subscription.subscription_plans sp ON sp.id = ts.plan_id
WHERE ts.subscription_status IN ('TRIAL', 'ACTIVE')
  AND (ts.current_period_end IS NULL OR ts.current_period_end > now());
