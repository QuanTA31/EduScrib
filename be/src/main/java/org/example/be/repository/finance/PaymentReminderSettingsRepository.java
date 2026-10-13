package org.example.be.repository.finance;

import org.example.be.entity.finance.PaymentReminderSettings;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentReminderSettingsRepository extends JpaRepository<PaymentReminderSettings, Long> {
}
