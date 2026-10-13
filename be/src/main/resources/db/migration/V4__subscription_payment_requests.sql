-- V4: teachers buy / renew a plan themselves (2026-09-30)
-- A payment row is created PENDING when the teacher picks a plan and cycle; the teacher transfers money with the
-- transfer reference (VietQR), the admin confirms it, and the subscription is activated or extended.

ALTER TABLE subscription.subscription_payments
  ADD COLUMN requested_plan_id      BIGINT       REFERENCES subscription.subscription_plans (id),
  ADD COLUMN billing_cycle          VARCHAR(20)  CHECK (billing_cycle IN ('MONTHLY', 'YEARLY')),
  ADD COLUMN plan_price_id          BIGINT       REFERENCES subscription.subscription_plan_prices (id),
  ADD COLUMN transfer_reference     VARCHAR(30),                         -- text the teacher puts in the bank transfer
  ADD COLUMN requested_by_user_id   BIGINT       REFERENCES identity.users (id),
  ADD COLUMN reviewed_by_user_id    BIGINT       REFERENCES identity.users (id),
  ADD COLUMN admin_note             VARCHAR(500);

CREATE UNIQUE INDEX ux_subscription_payments_transfer_reference
  ON subscription.subscription_payments (transfer_reference) WHERE transfer_reference IS NOT NULL;
CREATE INDEX ix_subscription_payments_pending
  ON subscription.subscription_payments (created_at) WHERE payment_status = 'PENDING';

-- Reminder "your plan ends in 7 days" is sent once per period
ALTER TABLE subscription.teacher_subscriptions
  ADD COLUMN renewal_reminder_sent_at TIMESTAMPTZ;
