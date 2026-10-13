package org.example.be.repository.calendar;

import org.example.be.entity.calendar.CalendarFeedToken;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CalendarFeedTokenRepository extends JpaRepository<CalendarFeedToken, Long> {

    /** Active feed token by the SHA-256 hash of the token in the URL. */
    Optional<CalendarFeedToken> findByTokenHashAndRevokedAtIsNull(String tokenHash);

    /** The user's active feed token, if any. */
    Optional<CalendarFeedToken> findByUserIdAndRevokedAtIsNull(Long userId);
}
