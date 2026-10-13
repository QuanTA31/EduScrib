package org.example.be.service.finance;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.config.EduscribProperties;
import org.example.be.service.scheduling.ScheduledJobLock;
import org.example.be.dto.finance.FinanceDtos.ReminderSettingsRequest;
import org.example.be.dto.finance.FinanceDtos.ReminderSettingsResponse;
import org.example.be.entity.finance.PaymentReminderDelivery;
import org.example.be.entity.finance.PaymentReminderSettings;
import org.example.be.entity.finance.TuitionInvoice;
import org.example.be.entity.finance.TuitionPayment;
import org.example.be.repository.finance.PaymentReminderDeliveryRepository;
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

    private final PaymentReminderSettingsRepository settingsRepository;
    private final PaymentReminderDeliveryRepository deliveryRepository;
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
     * Sends every reminder due on {@code today}; safe to run more than once a day. Settings and past reminders are
     * loaded up front (no query per invoice) and each invoice is sent in its own transaction, so one failure does not
     * undo the reminders already sent.
     */
    public int sendDueReminders(LocalDate today) {
        List<TuitionInvoice> open = invoiceRepository.findOpenWithDueDate();
        if (open.isEmpty()) {
            return 0;
        }
        Map<Long, PaymentReminderSettings> settingsByTeacher = settingsRepository
                .findAllById(open.stream().map(TuitionInvoice::getTeacherId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(PaymentReminderSettings::getTeacherId, Function.identity()));
        Map<Long, List<PaymentReminderDelivery>> previousByInvoice = deliveryRepository.findForOpenInvoices().stream()
                .collect(Collectors.groupingBy(PaymentReminderDelivery::getInvoiceId));
        int sent = 0;
        for (TuitionInvoice invoice : open) {
            PaymentReminderSettings s = settingsByTeacher.computeIfAbsent(invoice.getTeacherId(), PaymentReminderSettings::defaults);
            PaymentReminderDelivery.Kind kind = s.isEnabled()
                    ? dueKind(invoice, s, previousByInvoice.getOrDefault(invoice.getId(), List.of()), today) : null;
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
     * Which reminder the invoice needs today given the teacher's settings and the reminders already sent (newest
     * first), or null when none is due.
     */
    private PaymentReminderDelivery.Kind dueKind(TuitionInvoice invoice, PaymentReminderSettings s,
                                                 List<PaymentReminderDelivery> previous, LocalDate today) {
        LocalDate due = invoice.getDueDate();
        if (!today.isAfter(due)) {
            boolean alreadySent = previous.stream().anyMatch(d -> d.getReminderKind() == PaymentReminderDelivery.Kind.BEFORE_DUE);
            return !alreadySent && !today.isBefore(due.minusDays(s.getDaysBeforeDue())) ? PaymentReminderDelivery.Kind.BEFORE_DUE : null;
        }
        List<PaymentReminderDelivery> overdue = previous.stream()
                .filter(d -> d.getReminderKind() == PaymentReminderDelivery.Kind.OVERDUE
                        && d.getDeliveryChannel() == PaymentReminderDelivery.Channel.IN_APP)
                .toList();
        if (overdue.size() >= s.getMaxOverdueReminders() || today.isBefore(due.plusDays(s.getFirstOverdueAfterDays()))) {
            return null;
        }
        boolean waited = overdue.isEmpty() || !overdue.getFirst().getSentAt()
                .isAfter(Instant.now().minus(s.getRepeatOverdueEveryDays(), ChronoUnit.DAYS).plus(1, ChronoUnit.HOURS));
        return waited ? PaymentReminderDelivery.Kind.OVERDUE : null;
    }

    /** Sends one reminder (in-app, plus email when allowed) and records each channel; returns 1 when sent. */
    private int send(TuitionInvoice invoice, PaymentReminderDelivery.Kind kind) {
        long paid = paymentRepository.findByInvoiceIdAndVoidedAtIsNullOrderByPaidAt(invoice.getId()).stream()
                .mapToLong(TuitionPayment::getAmount).sum();
        String remaining = NumberFormat.getInstance(Locale.forLanguageTag("vi-VN")).format(invoice.getTotalAmount() - paid) + " đ";
        String title = kind == PaymentReminderDelivery.Kind.BEFORE_DUE
                ? "Nhắc học phí: phiếu " + invoice.getInvoiceNumber() + " đến hạn " + DAY.format(invoice.getDueDate())
                : "Học phí quá hạn: phiếu " + invoice.getInvoiceNumber();
        String body = kind == PaymentReminderDelivery.Kind.BEFORE_DUE
                ? "Số tiền cần đóng " + remaining + ", hạn " + DAY.format(invoice.getDueDate()) + ". Cảm ơn phụ huynh và học viên."
                : "Phiếu đã quá hạn " + DAY.format(invoice.getDueDate()) + ", còn " + remaining
                + ". Nếu đã chuyển khoản, vui lòng bỏ qua tin nhắn này.";
        boolean[] channels = notifier.send(invoice, "TUITION_REMINDER", title, body);
        if (!channels[0]) {
            return 0;
        }
        record(invoice.getId(), kind, PaymentReminderDelivery.Channel.IN_APP);
        if (channels[1]) {
            record(invoice.getId(), kind, PaymentReminderDelivery.Channel.EMAIL);
        }
        return 1;
    }

    /** Records a sent reminder for one channel. */
    private void record(Long invoiceId, PaymentReminderDelivery.Kind kind, PaymentReminderDelivery.Channel channel) {
        PaymentReminderDelivery delivery = new PaymentReminderDelivery();
        delivery.setInvoiceId(invoiceId);
        delivery.setReminderKind(kind);
        delivery.setDeliveryChannel(channel);
        deliveryRepository.save(delivery);
    }
}
