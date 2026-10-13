-- F3: an early-payment discount line belongs to the payment that triggered it (removed when payments are voided)
ALTER TABLE finance.tuition_invoice_lines
  ADD COLUMN related_payment_id BIGINT REFERENCES finance.tuition_payments (id);
CREATE INDEX ix_tuition_invoice_lines_payment ON finance.tuition_invoice_lines (related_payment_id)
  WHERE related_payment_id IS NOT NULL;

-- Link existing early-payment discount lines to the latest active payment of their invoice
UPDATE finance.tuition_invoice_lines l
SET related_payment_id = (
  SELECT p.id FROM finance.tuition_payments p
  WHERE p.invoice_id = l.invoice_id AND p.voided_at IS NULL
  ORDER BY p.paid_at DESC, p.id DESC LIMIT 1)
WHERE l.line_type = 'DISCOUNT' AND l.description LIKE 'Ưu đãi đóng sớm%' AND l.related_payment_id IS NULL;

-- The offer date used to be cleared when applied: restore it from "(trước dd/MM/yyyy)" in the line text
UPDATE finance.tuition_invoices i
SET early_discount_until = to_date(substring(l.description FROM '\(trước (\d{2}/\d{2}/\d{4})\)'), 'DD/MM/YYYY')
FROM finance.tuition_invoice_lines l
WHERE l.invoice_id = i.id AND l.related_payment_id IS NOT NULL
  AND i.early_discount_until IS NULL
  AND l.description ~ '\(trước \d{2}/\d{2}/\d{4}\)';

-- Orphan early-payment discount lines (every payment of the invoice was voided — the F3 bug): remove the line, give
-- the amount back to the invoice total (keeping total = subtotal - discount), restore the offer date from the line
-- text and reopen the invoice as ISSUED (no active payment is left).
WITH orphan AS (
  SELECT l.id
  FROM finance.tuition_invoice_lines l
  JOIN finance.tuition_invoices i ON i.id = l.invoice_id
  WHERE l.line_type = 'DISCOUNT' AND l.description LIKE 'Ưu đãi đóng sớm%' AND l.related_payment_id IS NULL
    AND i.invoice_status IN ('ISSUED', 'PARTIALLY_PAID', 'PAID')
    AND NOT EXISTS (SELECT 1 FROM finance.tuition_payments p WHERE p.invoice_id = l.invoice_id AND p.voided_at IS NULL)
), removed AS (
  DELETE FROM finance.tuition_invoice_lines l
  USING orphan o
  WHERE l.id = o.id
  RETURNING l.invoice_id, l.line_amount, l.description
), per_invoice AS (
  SELECT invoice_id,
         SUM(ABS(line_amount)) AS amount,
         MAX(to_date(substring(description FROM '\(trước (\d{2}/\d{2}/\d{4})\)'), 'DD/MM/YYYY')) AS offer_until
  FROM removed
  GROUP BY invoice_id
)
UPDATE finance.tuition_invoices i
SET discount_amount      = GREATEST(0, i.discount_amount - p.amount),
    total_amount         = i.subtotal_amount - GREATEST(0, i.discount_amount - p.amount),
    early_discount_until = COALESCE(i.early_discount_until, p.offer_until),
    invoice_status       = 'ISSUED',
    updated_at           = now()
FROM per_invoice p
WHERE i.id = p.invoice_id;
