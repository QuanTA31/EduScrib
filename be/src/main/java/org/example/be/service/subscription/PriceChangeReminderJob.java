package org.example.be.service.subscription;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.service.scheduling.ScheduledJobLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class PriceChangeReminderJob {

    private final SubscriptionService subscriptionService;
    private final ScheduledJobLock jobLock;

    /** Daily job at 08:00 (Vietnam time): reminds teachers of plan price changes taking effect soon. */
    @Scheduled(cron = "0 0 8 * * *", zone = "Asia/Ho_Chi_Minh")
    public void run() {
        jobLock.runExclusively("price-change-reminders", () -> {
            int sent = subscriptionService.sendPriceChangeReminders();
            if (sent > 0) {
                log.info("Sent {} price change reminders", sent);
            }
        });
    }
}
