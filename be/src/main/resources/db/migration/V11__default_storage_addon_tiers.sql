-- =============================================================================
-- V11 (2026-10-13): default storage add-on catalog — four base tiers (+5/+10/+25/+50 GB)
--   Yearly price = 10x monthly (same convention as the main plans); price per GB decreases with size.
--   The admin can still edit/disable any tier at /admin/plans; existing rows are never overwritten
--   except the two old dev demo rows (PLUS_5GB 29k/290k, PLUS_20GB 79k/790k) that still hold their seed values.
-- =============================================================================

-- 1. Old dev demo tiers still at their original seed values: move PLUS_5GB to the new price, stop selling PLUS_20GB
UPDATE subscription.storage_addons
SET monthly_price = 15000, yearly_price = 150000, display_order = 1
WHERE addon_code = 'PLUS_5GB' AND extra_bytes = 5368709120 AND monthly_price = 29000 AND yearly_price = 290000;

UPDATE subscription.storage_addons
SET is_active = FALSE
WHERE addon_code = 'PLUS_20GB' AND extra_bytes = 21474836480 AND monthly_price = 79000 AND yearly_price = 790000;

-- 2. Default tiers (skipped when the code already exists)
INSERT INTO subscription.storage_addons (addon_code, addon_name, extra_bytes, monthly_price, yearly_price, display_order, is_active)
VALUES ('PLUS_5GB',  'Thêm 5 GB',   5368709120,  15000,  150000, 1, TRUE),
       ('PLUS_10GB', 'Thêm 10 GB', 10737418240,  29000,  290000, 2, TRUE),
       ('PLUS_25GB', 'Thêm 25 GB', 26843545600,  59000,  590000, 3, TRUE),
       ('PLUS_50GB', 'Thêm 50 GB', 53687091200,  99000,  990000, 4, TRUE)
ON CONFLICT (addon_code) DO NOTHING;
