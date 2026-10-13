package org.example.be;

import org.example.be.service.administration.DataRetentionService;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.service.scheduling.ScheduledJobLock;
import org.example.be.dto.finance.FinanceDtos.GenerateInvoicesRequest;
import org.example.be.dto.finance.FinanceDtos.InvoiceResponse;
import org.example.be.entity.finance.FeeModel;
import org.example.be.service.finance.InvoiceService;
import org.example.be.service.finance.PaymentReminderService;
import org.example.be.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

/** Data-retention job, the scheduled-job lock and the tuition reminder job. */
class MaintenanceJobsTest extends IntegrationTest {

    @Autowired
    private DataRetentionService retentionService;
    @Autowired
    private ScheduledJobLock jobLock;
    @Autowired
    private PaymentReminderService reminderService;
    @Autowired
    private InvoiceService invoiceService;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private jakarta.persistence.EntityManager entityManager;

    /** Expired tokens (also inside a rotation chain), old notifications and finished emails go; recent and queued rows stay. */
    @Test
    void retentionDeletesOnlyRowsPastTheirPeriod() {
        Long user = createTeacher("Cô Lưu Trữ");
        Instant now = Instant.now();
        UUID family = UUID.randomUUID();
        Long fresh = refreshToken(user, family, now.plus(5, ChronoUnit.DAYS), null);
        Long expired = refreshToken(user, family, now.minus(20, ChronoUnit.DAYS), fresh);
        Long older = refreshToken(user, family, now.minus(30, ChronoUnit.DAYS), expired);
        // A token still valid that points to an expired one (e.g. after the token lifetime was shortened)
        Long linked = refreshToken(user, UUID.randomUUID(), now.plus(1, ChronoUnit.DAYS),
                refreshToken(user, UUID.randomUUID(), now.minus(40, ChronoUnit.DAYS), null));

        Long oldNotice = notification(user, now.minus(200, ChronoUnit.DAYS));
        Long newNotice = notification(user, now.minus(10, ChronoUnit.DAYS));
        Long oldSent = email("SENT", now.minus(100, ChronoUnit.DAYS));
        Long oldQueued = email("QUEUED", now.minus(100, ChronoUnit.DAYS));
        Long newSent = email("SENT", now.minus(5, ChronoUnit.DAYS));

        Map<String, Integer> deleted = retentionService.purgeExpired(now);

        assertThat(deleted.get("refresh_tokens")).isGreaterThanOrEqualTo(3);
        assertThat(exists("identity.refresh_tokens", older)).isFalse();
        assertThat(exists("identity.refresh_tokens", expired)).isFalse();
        assertThat(exists("identity.refresh_tokens", fresh)).isTrue();
        assertThat(exists("identity.refresh_tokens", linked)).isTrue();
        assertThat(exists("platform.in_app_notifications", oldNotice)).isFalse();
        assertThat(exists("platform.in_app_notifications", newNotice)).isTrue();
        assertThat(exists("platform.email_deliveries", oldSent)).isFalse();
        assertThat(exists("platform.email_deliveries", oldQueued)).isTrue();
        assertThat(exists("platform.email_deliveries", newSent)).isTrue();
    }

    /** A job is skipped while another connection (another app instance) holds its lock, and runs once it is released. */
    @Test
    void jobLockSkipsWhileAnotherInstanceRunsTheJob() throws Exception {
        String job = "test-job-" + UUID.randomUUID();
        AtomicBoolean ran = new AtomicBoolean();
        try (Connection other = dataSource.getConnection(); Statement statement = other.createStatement()) {
            statement.execute("select pg_advisory_lock(hashtext('" + job + "'))");
            assertThat(jobLock.runExclusively(job, () -> ran.set(true))).isFalse();
            assertThat(ran).isFalse();
            statement.execute("select pg_advisory_unlock(hashtext('" + job + "'))");
        }
        assertThat(jobLock.runExclusively(job, () -> ran.set(true))).isTrue();
        assertThat(ran).isTrue();
    }

    /** Before-due reminder once, then one overdue reminder after the due date; running twice a day sends nothing more. */
    @Test
    void tuitionRemindersAreSentOncePerStep() {
        Long teacher = createTeacher("Cô Nhắc Phí");
        LocalDate start = LocalDate.now().withDayOfMonth(1);
        ClassDetailResponse classroom = createClass(teacher, "Toán 6", FeeModel.MONTHLY, 500_000, start);
        Long[] student = createStudentAccount("Học Viên Nợ");
        enrollAccount(teacher, student[1], classroom.id(), start);
        InvoiceResponse draft = invoiceService.generate(teacher, new GenerateInvoicesRequest(classroom.id(), start,
                LocalDate.now())).invoices().getFirst();
        LocalDate due = invoiceService.issue(teacher, draft.id()).dueDate();

        reminderService.sendDueReminders(due);
        reminderService.sendDueReminders(due);
        assertThat(reminders(draft.id(), "BEFORE_DUE")).isEqualTo(1);

        reminderService.sendDueReminders(due.plusDays(1));
        reminderService.sendDueReminders(due.plusDays(1));
        assertThat(reminders(draft.id(), "OVERDUE")).isEqualTo(1);
    }

    /** Inserts a refresh token; returns its id. */
    private Long refreshToken(Long userId, UUID family, Instant expiresAt, Long replacedBy) {
        return jdbc.sql("""
                        insert into identity.refresh_tokens (user_id, token_hash, token_family_id, replaced_by_token_id, expires_at)
                        values (?, ?, ?, ?, ?) returning id
                        """)
                .params(userId, (UUID.randomUUID().toString() + UUID.randomUUID()).replace("-", ""), family, replacedBy,
                        Timestamp.from(expiresAt))
                .query(Long.class).single();
    }

    /** Inserts an in-app notification created at the given time; returns its id. */
    private Long notification(Long userId, Instant createdAt) {
        return jdbc.sql("""
                        insert into platform.in_app_notifications (recipient_user_id, notification_type, title, created_at)
                        values (?, 'TEST', 'Thông báo', ?) returning id
                        """).params(userId, Timestamp.from(createdAt)).query(Long.class).single();
    }

    /** Inserts an outbox email with the given status, created at the given time; returns its id. */
    private Long email(String status, Instant createdAt) {
        return jdbc.sql("""
                        insert into platform.email_deliveries
                          (recipient_email, email_template, subject, body_html, delivery_status, scheduled_at, created_at)
                        values ('hv@test.local', 'TEST', 'Tiêu đề', '<p>Nội dung</p>', ?, ?, ?) returning id
                        """)
                .params(status, Timestamp.from(Instant.now().plus(1, ChronoUnit.DAYS)), Timestamp.from(createdAt))
                .query(Long.class).single();
    }

    /** Whether a row with the id exists in the table. */
    private boolean exists(String table, Long id) {
        return jdbc.sql("select count(*) from " + table + " where id = ?").param(id).query(Long.class).single() > 0;
    }

    /** Reminders of the given kind (BEFORE_DUE / OVERDUE) recorded on the invoice's reminder columns. */
    private long reminders(Long invoiceId, String kind) {
        return jdbc.sql("""
                        select case when ? = 'BEFORE_DUE' then (case when before_due_reminded_at is null then 0 else 1 end)
                                    else overdue_reminder_count end
                        from finance.tuition_invoices where id = ?
                        """).params(kind, invoiceId).query(Long.class).single();
    }

    /** Overdue reminders stop at maxOverdueReminders and paid invoices are never reminded. */
    @Test
    void overdueRemindersAreCappedAndPaidInvoicesSkipped() {
        Long teacher = createTeacher("Cô Nhắc Giới Hạn");
        LocalDate start = LocalDate.now().withDayOfMonth(1);
        ClassDetailResponse classroom = createClass(teacher, "Toán 7", FeeModel.MONTHLY, 500_000, start);
        Long[] debtor = createStudentAccount("Học Viên Nợ Hai");
        Long[] payer = createStudentAccount("Học Viên Đã Đóng");
        enrollAccount(teacher, debtor[1], classroom.id(), start);
        enrollAccount(teacher, payer[1], classroom.id(), start);
        reminderService.updateSettings(teacher,
                new org.example.be.dto.finance.FinanceDtos.ReminderSettingsRequest(true, 3, 1, 1, 2));
        var drafts = invoiceService.generate(teacher, new GenerateInvoicesRequest(classroom.id(), start, LocalDate.now())).invoices();
        LocalDate due = null;
        Long paidInvoice = null;
        Long openInvoice = null;
        for (InvoiceResponse draft : drafts) {
            InvoiceResponse issued = invoiceService.issue(teacher, draft.id());
            due = issued.dueDate();
            if (issued.studentId().equals(payer[1])) {
                paidInvoice = issued.id();
                invoiceService.recordPayment(teacher, issued.id(), new org.example.be.dto.finance.FinanceDtos.PaymentRequest(
                        issued.totalAmount(), null, org.example.be.entity.finance.TuitionPayment.Method.CASH, null, null));
            } else {
                openInvoice = issued.id();
            }
        }
        LocalDate today = due.plusDays(2);
        for (int i = 0; i < 4; i++) {
            reminderService.sendDueReminders(today);
            entityManager.flush();
            jdbc.sql("update finance.tuition_invoices set last_overdue_reminded_at = now() - interval '3 days' where id = ?")
                    .param(openInvoice).update();
            entityManager.clear();
        }
        assertThat(reminders(openInvoice, "OVERDUE")).isEqualTo(2);
        assertThat(reminders(paidInvoice, "OVERDUE")).isZero();
        assertThat(reminders(paidInvoice, "BEFORE_DUE")).isZero();
    }
}
