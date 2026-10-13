package org.example.be.entity.finance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.Instant;

@Getter
@Setter
@Entity
@Table(schema = "finance", name = "payment_reminder_deliveries")
public class PaymentReminderDelivery extends BaseEntity {

    public enum Kind { BEFORE_DUE, OVERDUE }

    public enum Channel { IN_APP, EMAIL }

    @Column(name = "invoice_id", nullable = false)
    private Long invoiceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "reminder_kind", nullable = false, length = 20)
    private Kind reminderKind;

    @Enumerated(EnumType.STRING)
    @Column(name = "delivery_channel", nullable = false, length = 20)
    private Channel deliveryChannel;

    @Column(name = "sent_at", nullable = false)
    private Instant sentAt = Instant.now();
}
