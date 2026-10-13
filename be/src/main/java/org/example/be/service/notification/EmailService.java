package org.example.be.service.notification;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.config.EduscribProperties;
import org.example.be.entity.notification.EmailDelivery;
import org.example.be.repository.notification.EmailDeliveryRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;

import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Email outbox: {@link #queue} stores the message in the caller's transaction; a job sends it (retried 3 times).
 * With eduscrib.mail.enabled=false (dev) the message is only logged.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmailService {

    private static final int MAX_ATTEMPTS = 3;
    private static final int BATCH_SIZE = 20;

    private final EmailDeliveryRepository deliveryRepository;
    private final ObjectProvider<JavaMailSender> mailSender;
    private final EduscribProperties properties;

    /** Queues an email with the standard layout. {@code paragraphs} are plain text (escaped here). */
    @Transactional
    public void queue(String to, Long userId, String template, String subject, String heading,
                      String buttonLabel, String buttonPath, String... paragraphs) {
        if (to == null || to.isBlank()) {
            return;
        }
        EmailDelivery delivery = new EmailDelivery();
        delivery.setRecipientEmail(to.trim().toLowerCase());
        delivery.setRecipientUserId(userId);
        delivery.setEmailTemplate(template);
        delivery.setSubject(subject.length() > 300 ? subject.substring(0, 300) : subject);
        delivery.setBodyHtml(layout(heading, paragraphs, buttonLabel, buttonPath));
        deliveryRepository.save(delivery);
    }

    /** Absolute app URL for a path (used in email buttons). */
    public String link(String path) {
        return properties.appUrl().replaceAll("/+$", "") + path;
    }

    /**
     * Every 30 s: sends up to 20 due emails; failures are retried with growing delay and marked FAILED after the last
     * attempt. Rows are locked with SKIP LOCKED, so several app instances can run this safely.
     */
    @Scheduled(fixedDelay = 30_000, initialDelay = 20_000)
    @Transactional
    public void sendDue() {
        for (EmailDelivery delivery : deliveryRepository.lockDue(Instant.now(), BATCH_SIZE)) {
            delivery.setAttemptCount(delivery.getAttemptCount() + 1);
            try {
                send(delivery);
                delivery.setDeliveryStatus(EmailDelivery.Status.SENT);
                delivery.setSentAt(Instant.now());
                delivery.setLastError(null);
            } catch (Exception e) {
                String error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                delivery.setLastError(error.length() > 1000 ? error.substring(0, 1000) : error);
                if (delivery.getAttemptCount() >= MAX_ATTEMPTS) {
                    delivery.setDeliveryStatus(EmailDelivery.Status.FAILED);
                } else {
                    delivery.setScheduledAt(Instant.now().plus(5L * delivery.getAttemptCount(), ChronoUnit.MINUTES));
                }
                log.warn("Email {} to {} failed (attempt {}): {}", delivery.getId(), delivery.getRecipientEmail(),
                        delivery.getAttemptCount(), error);
            }
        }
    }

    /** Sends through SMTP when mail is enabled; otherwise only logs the email. */
    private void send(EmailDelivery delivery) throws Exception {
        JavaMailSender sender = mailSender.getIfAvailable();
        if (properties.mail() == null || !properties.mail().enabled() || sender == null) {
            log.info("[mail disabled] To: {} | {} | template {}", delivery.getRecipientEmail(), delivery.getSubject(),
                    delivery.getEmailTemplate());
            log.debug("[mail disabled] body: {}", delivery.getBodyHtml());
            return;
        }
        MimeMessage message = sender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
        helper.setFrom(properties.mail().from(), properties.mail().fromName());
        helper.setTo(delivery.getRecipientEmail());
        helper.setSubject(delivery.getSubject());
        helper.setText(delivery.getBodyHtml(), true);
        sender.send(message);
    }

    /** Wraps escaped paragraphs and an optional button in the shared HTML email layout. */
    private String layout(String heading, String[] paragraphs, String buttonLabel, String buttonPath) {
        StringBuilder body = new StringBuilder();
        for (String paragraph : paragraphs) {
            body.append("<p style=\"margin:0 0 12px;color:#5a6454;line-height:1.6\">")
                    .append(HtmlUtils.htmlEscape(paragraph)).append("</p>");
        }
        String button = buttonLabel == null ? "" : """
                <p style="margin:24px 0"><a href="%s" style="background:#35502a;color:#fff;padding:12px 20px;border-radius:6px;text-decoration:none;font-weight:600">%s</a></p>
                """.formatted(HtmlUtils.htmlEscape(link(buttonPath)), HtmlUtils.htmlEscape(buttonLabel));
        return """
                <div style="font-family:Arial,Helvetica,sans-serif;background:#f1f4f6;padding:24px">
                  <div style="max-width:560px;margin:0 auto;background:#fff;border-radius:8px;padding:28px">
                    <p style="margin:0 0 20px;font-weight:700;color:#35502a;letter-spacing:.05em">EDUSCRIB</p>
                    <h1 style="margin:0 0 16px;font-size:20px;color:#0f1a0a">%s</h1>
                    %s%s
                    <p style="margin:24px 0 0;font-size:12px;color:#8a9285">Email tự động từ EduScrib, vui lòng không trả lời email này.</p>
                  </div>
                </div>
                """.formatted(HtmlUtils.htmlEscape(heading), body, button);
    }
}
