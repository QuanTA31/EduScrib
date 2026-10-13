package org.example.be.entity.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.Instant;

/**
 * A teacher's own PayOS account used for tuition payments. Keys are encrypted with {@code SecretCipher}; only their last
 * 4 characters are ever returned by the API.
 */
@Getter
@Setter
@Entity
@Table(schema = "payment", name = "teacher_payos_accounts")
public class TeacherPayosAccount extends BaseEntity {

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(name = "client_id_encrypted", nullable = false, length = 500)
    private String clientIdEncrypted;

    @Column(name = "api_key_encrypted", nullable = false, length = 500)
    private String apiKeyEncrypted;

    @Column(name = "checksum_key_encrypted", nullable = false, length = 500)
    private String checksumKeyEncrypted;

    @Column(name = "client_id_last4", nullable = false, length = 4)
    private String clientIdLast4;

    @Column(name = "api_key_last4", nullable = false, length = 4)
    private String apiKeyLast4;

    @Column(name = "checksum_key_last4", nullable = false, length = 4)
    private String checksumKeyLast4;

    /** Random path segment of the teacher's webhook URL. */
    @Column(name = "webhook_token", nullable = false, length = 64)
    private String webhookToken;

    /** Set when PayOS accepted the webhook URL; PayOS is offered to students only then. */
    @Column(name = "webhook_confirmed_at")
    private Instant webhookConfirmedAt;

    @Column(name = "last_error", length = 500)
    private String lastError;
}
