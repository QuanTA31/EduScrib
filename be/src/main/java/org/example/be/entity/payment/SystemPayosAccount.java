package org.example.be.entity.payment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.Instant;

/**
 * EduScrib's own PayOS account (plan payments) entered by the admin in the app. Versioned: connecting new keys retires
 * the active row (at most one row has {@code retiredAt == null}); plan checkouts keep the id of the row they were
 * created with. Keys are encrypted with {@code SecretCipher} and erased ({@code keysErasedAt}) a few days after the row
 * is retired; only their last 4 characters are ever returned by the API.
 */
@Getter
@Setter
@Entity
@Table(schema = "finance", name = "system_payos_accounts")
public class SystemPayosAccount extends BaseEntity {

    /** Encrypted client id; null once the keys are erased. */
    @Column(name = "client_id_encrypted", length = 500)
    private String clientIdEncrypted;

    @Column(name = "api_key_encrypted", length = 500)
    private String apiKeyEncrypted;

    @Column(name = "checksum_key_encrypted", length = 500)
    private String checksumKeyEncrypted;

    @Column(name = "client_id_last4", nullable = false, length = 4)
    private String clientIdLast4;

    @Column(name = "api_key_last4", nullable = false, length = 4)
    private String apiKeyLast4;

    @Column(name = "checksum_key_last4", nullable = false, length = 4)
    private String checksumKeyLast4;

    /** Last successful PayOS confirm-webhook of the system webhook URL. */
    @Column(name = "webhook_confirmed_at")
    private Instant webhookConfirmedAt;

    /** Last failed confirm-webhook (cleared on success). */
    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "connected_by_user_id")
    private Long connectedByUserId;

    /** Set when replaced by newer keys or disconnected; null = the active account. */
    @Column(name = "retired_at")
    private Instant retiredAt;

    @Column(name = "retired_by_user_id")
    private Long retiredByUserId;

    /** Set when the retention job (or a same-channel key change) erased the encrypted keys. */
    @Column(name = "keys_erased_at")
    private Instant keysErasedAt;
}
