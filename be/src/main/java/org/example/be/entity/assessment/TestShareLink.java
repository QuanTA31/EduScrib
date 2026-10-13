package org.example.be.entity.assessment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/** Link + passcode for taking a test without an account (both shown to the teacher once). */
@Getter
@Setter
@Entity
@Table(schema = "assessment", name = "test_share_links")
public class TestShareLink extends BaseEntity {

    @Column(name = "test_id", nullable = false)
    private Long testId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "token_hash", nullable = false, length = 64, unique = true)
    private String tokenHash;

    @Column(name = "passcode_hash", nullable = false)
    private String passcodeHash;

    @Column(name = "revoked_at")
    private Instant revokedAt;
}
