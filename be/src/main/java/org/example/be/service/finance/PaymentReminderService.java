package org.example.be.service.finance;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.config.EduscribProperties;
import org.example.be.service.scheduling.ScheduledJobLock;
import org.example.be.dto.finance.FinanceDtos.ReminderSettingsRequest;
import org.example.be.dto.finance.FinanceDtos.ReminderSettingsResponse;
import org.example.be.entity.finance.PaymentReminderSettings;
import org.example.be.entity.finance.TuitionInvoice;
import org.example.be.entity.finance.TuitionPayment;
import org.example.be.repository.finance.PaymentReminderSettingsRepository;
import org.example.be.repository.finance.TuitionInvoiceRepository;
import org.example.be.repository.finance.TuitionPaymentRepository;
import org.example.be.service.subscription.SubscriptionService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Polite tuition reminders before the due date and after it (repeated, capped), per teacher settings. */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentReminderService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** Kind of reminder an invoice needs today. */
    private enum Kind { BEFORE_DUE, OVERDUE }

    private final PaymentReminderSettingsRepository settingsRepository;
    private final TuitionInvoiceRepository invoiceRepository;
    private final TuitionPaymentRepository paymentRepository;
    private final TuitionNotifier notifier;
    private final SubscriptionService subscriptionService;
    private final EduscribProperties properties;
    private final ScheduledJobLock jobLock;
    private final TransactionTemplate transactions;

    /** Teacher's reminder settings (defaults when never saved) and whether the plan allows email reminders. */
    @Transactional(readOnly = true)
    public ReminderSettingsResponse settings(Long teacherId) {
        PaymentReminderSettings s = settingsRepository.findById(teacherId).orElseGet(() -> PaymentReminderSettings.defaults(teacherId));
        return toResponse(s, teacherId);
    }

    /** Saves the teacher's reminder schedule. */
    @Transactional
    public ReminderSettingsResponse updateSettings(Long teacherId, ReminderSettingsRequest request) {
        PaymentReminderSettings s = settingsRepository.findById(teacherId).orElseGet(() -> PaymentReminderSettings.defaults(teacherId));
        s.setEnabled(request.enabled());
        s.setDaysBeforeDue(request.daysBeforeDue());
        s.setFirstOverdueAfterDays(request.firstOverdueAfterDays());
        s.setRepeatOverdueEveryDays(request.repeatOverdueEveryDays());
        s.setMaxOverdueReminders(request.maxOverdueReminders());
        return toResponse(settingsRepository.save(s), teacherId);
    }

    /** Maps settings to the DTO, including the email feature flag of the plan. */
    private ReminderSettingsResponse toResponse(PaymentReminderSettings s, Long teacherId) {
        return new ReminderSettingsResponse(s.isEnabled(), s.getDaysBeforeDue(), s.getFirstOverdueAfterDays(),
                s.getRepeatOverdueEveryDays(), s.getMaxOverdueReminders(),
                subscriptionService.hasFeature(teacherId, TuitionNotifier.EMAIL_FEATURE));
    }

    /** Daily job at 08:00 (Vietnam time): sends before-due and overdue tuition reminders. */
    @Scheduled(cron = "0 0 8 * * *", zone = "Asia/Ho_Chi_Minh")
    public void daily() {
        jobLock.runExclusively("tuition-reminders", () -> {
            int sent = sendDueReminders(LocalDate.now(properties.zoneId()));
            if (sent > 0) {
                log.info("Sent {} tuition reminders", sent);
            }
        });
    }

    /**
     * Sends every reminder due on {@code today}; safe to run more than once a day. Settings are loaded up front (no
     * query per invoice), past reminders are read from the invoice's reminder columns, and each invoice is sent in its
     * own transaction, so one failure does not undo the reminders already sent.
     */
    public int sendDueReminders(LocalDate today) {
        List<TuitionInvoice> open = invoiceRepository.findOpenWithDueDate();
        if (open.isEmpty()) {
            return 0;
        }
        Map<Long, PaymentReminderSettings> settingsByTeacher = settingsRepository
                .findAllById(open.stream().map(TuitionInvoice::getTeacherId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(PaymentReminderSettings::getTeacherId, Function.identity()));
        int sent = 0;
        for (TuitionInvoice invoice : open) {
            PaymentReminderSettings s = settingsByTeacher.computeIfAbsent(invoice.getTeacherId(), PaymentReminderSettings::defaults);
            Kind kind = s.isEnabled() ? dueKind(invoice, s, today) : null;
            if (kind == null) {
                continue;
            }
            try {
                Integer result = transactions.execute(status -> send(invoice, kind));
                sent += result == null ? 0 : result;
            } catch (RuntimeException e) {
                log.warn("Tuition reminder for invoice {} failed: {}", invoice.getId(), e.getMessage());
            }
        }
        return sent;
    }

    /**
     * Which reminder the invoice needs today given the teacher's settings and the reminders already sent (the
     * invoice's reminder columns), or null when none is due: the before-due reminder once, from
     * {@code daysBeforeDue} days before the due date; overdue reminders from {@code firstOverdueAfterDays} after it, at
     * most {@code maxOverdueReminders}, each {@code repeatOverdueEveryDays} apart (1 hour tolerance for job timing).
     */
    private Kind dueKind(TuitionInvoice invoice, PaymentReminderSettings s, LocalDate today) {
        LocalDate due = invoice.getDueDate();
        if (!today.isAfter(due)) {
            boolean alreadySent = invoice.getBeforeDueRemindedAt() != null;
            return !alreadySent && !today.isBefore(due.minusDays(s.getDaysBeforeDue())) ? Kind.BEFORE_DUE : null;
        }
        if (invoice.getOverdueReminderCount() >= s.getMaxOverdueReminders()
                || today.isBefore(due.plusDays(s.getFirstOverdueAfterDays()))) {
            return null;
        }
        Instant last = invoice.getLastOverdueRemindedAt();
        boolean waited = last == null
                || !last.isAfter(Instant.now().minus(s.getRepeatOverdueEveryDays(), ChronoUnit.DAYS).plus(1, ChronoUnit.HOURS));
        return waited ? Kind.OVERDUE : null;
    }

    /**
     * Sends one reminder (in-app, plus email when allowed) and records it on the invoice when the in-app notice went
     * out; returns 1 when sent.
     */
    private int send(TuitionInvoice invoice, Kind kind) {
        long paid = paymentRepository.findByInvoiceIdAndVoidedAtIsNullOrderByPaidAt(invoice.getId()).stream()
                .mapToLong(TuitionPayment::getAmount).sum();
        String remaining = NumberFormat.getInstance(Locale.forLanguageTag("vi-VN")).format(invoice.getTotalAmount() - paid) + " đ";
        String title = kind == Kind.BEFORE_DUE
                ? "Nhắc học phí: phiếu " + invoice.getInvoiceNumber() + " đến hạn " + DAY.format(invoice.getDueDate())
                : "Học phí quá hạn: phiếu " + invoice.getInvoiceNumber();
        String body = kind == Kind.BEFORE_DUE
                ? "Số tiền cần đóng " + remaining + ", hạn " + DAY.format(invoice.getDueDate()) + ". Cảm ơn phụ huynh và học viên."
                : "Phiếu đã quá hạn " + DAY.format(invoice.getDueDate()) + ", còn " + remaining
                + ". Nếu đã chuyển khoản, vui lòng bỏ qua tin nhắn này.";
        boolean[] channels = notifier.send(invoice, "TUITION_REMINDER", title, body);
        if (!channels[0]) {
            return 0;
        }
        // Bulk update (the columns are read-only on the entity); the in-memory copy is kept in step for callers that
        // run inside one persistence context (the invoice may then be managed and returned again by the next query).
        Instant now = Instant.now();
        if (kind == Kind.BEFORE_DUE) {
            invoiceRepository.markBeforeDueReminded(invoice.getId(), now);
            invoice.setBeforeDueRemindedAt(now);
        } else {
            invoiceRepository.markOverdueReminded(invoice.getId(), now);
            invoice.setOverdueReminderCount(invoice.getOverdueReminderCount() + 1);
            invoice.setLastOverdueRemindedAt(now);
        }
        return 1;
    }
}
