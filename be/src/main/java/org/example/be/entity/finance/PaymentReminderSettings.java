package org.example.be.entity.finance;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/** Teacher's tuition reminder schedule; a teacher without a row uses the defaults below. */
@Getter
@Setter
@Entity
@Table(schema = "finance", name = "payment_reminder_settings")
public class PaymentReminderSettings {

    @Id
    @Column(name = "teacher_id")
    private Long teacherId;

    @Column(name = "is_enabled", nullable = false)
    private boolean enabled = true;

    @Column(name = "days_before_due", nullable = false)
    private int daysBeforeDue = 3;

    @Column(name = "first_overdue_after_days", nullable = false)
    private int firstOverdueAfterDays = 1;

    @Column(name = "repeat_overdue_every_days", nullable = false)
    private int repeatOverdueEveryDays = 7;

    @Column(name = "max_overdue_reminders", nullable = false)
    private int maxOverdueReminders = 3;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Unsaved settings with the default schedule for a teacher who never changed them. */
    public static PaymentReminderSettings defaults(Long teacherId) {
        PaymentReminderSettings settings = new PaymentReminderSettings();
        settings.setTeacherId(teacherId);
        return settings;
    }

    /** Sets both timestamps when the settings are first saved. */
    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    /** Refreshes the update timestamp on every change. */
    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
