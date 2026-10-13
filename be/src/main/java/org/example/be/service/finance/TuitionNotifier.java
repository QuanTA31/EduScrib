package org.example.be.service.finance;

import lombok.RequiredArgsConstructor;
import org.example.be.auth.entity.User;
import org.example.be.auth.repository.UserRepository;
import org.example.be.entity.finance.TuitionInvoice;
import org.example.be.service.notification.EmailService;
import org.example.be.service.notification.NotificationService;
import org.example.be.service.subscription.SubscriptionService;
import org.example.be.entity.user.Student;
import org.example.be.repository.user.StudentRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Tuition messages to a student: in-app on the student account, email to the account email and the guardian email.
 * Account-less ("management only") students never receive anything. Emails need the PAYMENT_REMINDER_EMAIL plan feature.
 */
@Component
@RequiredArgsConstructor
public class TuitionNotifier {

    public static final String EMAIL_FEATURE = "PAYMENT_REMINDER_EMAIL";

    private final StudentRepository studentRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final EmailService emailService;
    private final SubscriptionService subscriptionService;

    /** Returns which channels were used: [inApp, email]. */
    @Transactional
    public boolean[] send(TuitionInvoice invoice, String type, String title, String body) {
        Student student = studentRepository.findById(invoice.getStudentId()).orElse(null);
        if (student == null || student.getUserId() == null) {
            return new boolean[]{false, false};
        }
        notificationService.notify(student.getUserId(), type, title, body, "/learn/tuition");
        boolean emailed = false;
        if (subscriptionService.hasFeature(invoice.getTeacherId(), EMAIL_FEATURE)) {
            Set<String> recipients = new LinkedHashSet<>();
            userRepository.findById(student.getUserId()).map(User::getEmail).ifPresent(recipients::add);
            if (student.getGuardianEmail() != null && !student.getGuardianEmail().isBlank()) {
                recipients.add(student.getGuardianEmail().trim().toLowerCase());
            }
            for (String email : recipients) {
                emailService.queue(email, student.getUserId(), type, title, title, "Xem phiếu và mã VietQR",
                        "/learn/tuition", "Học viên: " + student.getDisplayName(), body);
                emailed = true;
            }
        }
        return new boolean[]{true, emailed};
    }
}
