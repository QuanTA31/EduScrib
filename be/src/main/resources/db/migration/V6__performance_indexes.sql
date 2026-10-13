-- V6: indexes for queries that scanned whole tables, plus indexes needed by the data-retention job (2026-10-01)
-- Indexes only; no table, column or data changes.

-- Attendance stats by teacher (dashboard, student list, absence report) and by class (attendance grade component)
CREATE INDEX ix_session_attendances_teacher ON classroom.session_attendances (teacher_id);
CREATE INDEX ix_session_attendances_class   ON classroom.session_attendances (class_id);

-- Auto-submit job (every minute): in-progress attempts past their deadline
CREATE INDEX ix_test_attempts_in_progress_deadline ON assessment.test_attempts (deadline_at)
  WHERE attempt_status = 'IN_PROGRESS';
-- Attempts matched to a student by the teacher (student history, topic mastery, monthly report)
CREATE INDEX ix_test_attempts_matched_student ON assessment.test_attempts (matched_student_id)
  WHERE matched_student_id IS NOT NULL;
-- Deleting a test question checks the answers that reference it
CREATE INDEX ix_test_attempt_answers_test_question ON assessment.test_attempt_answers (test_question_id);

-- Tuition by class and period (Excel tuition report, class tuition tab)
CREATE INDEX ix_tuition_invoices_class_period ON finance.tuition_invoices (class_id, billing_period_start);
-- Releasing session adjustments when a draft invoice is deleted
CREATE INDEX ix_session_count_adjustments_invoice ON finance.session_count_adjustments (applied_to_invoice_id)
  WHERE applied_to_invoice_id IS NOT NULL;

-- A student's own join requests
CREATE INDEX ix_class_join_requests_student ON classroom.class_join_requests (student_id);

-- Retention job: expired refresh tokens are deleted; each delete checks the token that replaced it
CREATE INDEX ix_refresh_tokens_replaced_by ON identity.refresh_tokens (replaced_by_token_id)
  WHERE replaced_by_token_id IS NOT NULL;
-- Retention job: old notifications and sent/failed emails
CREATE INDEX ix_in_app_notifications_created ON notification.in_app_notifications (created_at);
CREATE INDEX ix_email_deliveries_finished ON notification.email_deliveries (created_at)
  WHERE delivery_status <> 'QUEUED';
CREATE INDEX ix_email_deliveries_recipient ON notification.email_deliveries (recipient_user_id)
  WHERE recipient_user_id IS NOT NULL;
