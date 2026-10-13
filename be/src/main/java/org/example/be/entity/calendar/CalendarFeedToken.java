package org.example.be.entity.calendar;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/** Secret iCal feed link of a teacher or student (only the hash is stored; the link is shown once). */
@Getter
@Setter
@Entity
@Table(schema = "identity", name = "calendar_feed_tokens")
public class CalendarFeedToken extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "token_hash", nullable = false, length = 64, unique = true)
    private String tokenHash;

    @Column(name = "revoked_at")
    private Instant revokedAt;
}
