package org.example.be.controller.calendar;

import lombok.RequiredArgsConstructor;
import org.example.be.service.calendar.CalendarFeedService;
import org.example.be.service.calendar.CalendarFeedService.FeedStatus;
import org.example.be.auth.security.AuthenticatedUser;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class CalendarFeedController {

    private final CalendarFeedService feedService;

    /**
     * GET /api/v1/account/calendar-feed — signed-in teacher or student; whether a secret iCal link is active (the URL
     * is shown only when created).
     */
    @GetMapping("/api/v1/account/calendar-feed")
    public FeedStatus status() {
        return feedService.status(AuthenticatedUser.currentUserId());
    }

    /**
     * POST /api/v1/account/calendar-feed — signed-in teacher or student; creates a new secret iCal link, revoking the
     * old one.
     */
    @PostMapping("/api/v1/account/calendar-feed")
    public FeedStatus rotate() {
        return feedService.rotate(AuthenticatedUser.currentUserId());
    }

    /** DELETE /api/v1/account/calendar-feed — signed-in teacher or student; turns the iCal link off. */
    @DeleteMapping("/api/v1/account/calendar-feed")
    public void revoke() {
        feedService.revoke(AuthenticatedUser.currentUserId());
    }

    /** Public, secured by the unguessable token in the URL. */
    @GetMapping("/api/v1/public/calendar/{token}.ics")
    public ResponseEntity<String> feed(@PathVariable String token) {
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "calendar", java.nio.charset.StandardCharsets.UTF_8))
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=900")
                .body(feedService.ics(token));
    }
}
