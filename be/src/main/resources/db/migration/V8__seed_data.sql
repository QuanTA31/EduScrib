-- Seed data: the 4 subscription plans and the default storage add-on tiers.
-- Baseline 2026-10-13, squashed from V1–V17 (never edit after it has run; add V9+ instead).
-- The single admin account is NOT seeded here: the application creates it on first start from environment variables.

-- 4 plans; prices, limits and features are set by the admin (PlanDefaultsBootstrap seeds them on prod only)
INSERT INTO subscription.subscription_plans (plan_code, plan_name, display_order, is_default_plan) VALUES
  ('FREE',   'Free',   1, TRUE),
  ('BASIC',  'Basic',  2, FALSE),
  ('PRO',    'Pro',    3, FALSE),
  ('STUDIO', 'Studio', 4, FALSE);

-- Default storage add-on tiers (yearly = 10 x monthly)
INSERT INTO subscription.storage_addons (addon_code, addon_name, extra_bytes, monthly_price, yearly_price, display_order, is_active)
VALUES ('PLUS_5GB',  'Thêm 5 GB',   5368709120,  15000,  150000, 1, TRUE),
       ('PLUS_10GB', 'Thêm 10 GB', 10737418240,  29000,  290000, 2, TRUE),
       ('PLUS_25GB', 'Thêm 25 GB', 26843545600,  59000,  590000, 3, TRUE),
       ('PLUS_50GB', 'Thêm 50 GB', 53687091200,  99000,  990000, 4, TRUE);
