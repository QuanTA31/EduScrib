package org.example.be.repository.notification;

import org.example.be.entity.notification.EmailDelivery;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;

public interface EmailDeliveryRepository extends JpaRepository<EmailDelivery, Long> {

    /**
     * Queued emails whose scheduled time has passed, oldest first, locked for this transaction; rows already locked
     * by another app instance are skipped, so no email is sent twice.
     */
    @Query(value = """
            select * from notification.email_deliveries
            where delivery_status = 'QUEUED' and scheduled_at <= :now
            order by scheduled_at
            limit :limit
            for update skip locked
            """, nativeQuery = true)
    List<EmailDelivery> lockDue(Instant now, int limit);

    /** Counts emails with the given delivery status. */
    long countByDeliveryStatus(EmailDelivery.Status status);
}
