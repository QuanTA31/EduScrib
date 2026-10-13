package org.example.be.service.calendar;

import lombok.RequiredArgsConstructor;
import org.example.be.auth.entity.User;
import org.example.be.auth.entity.UserRole;
import org.example.be.auth.repository.UserRepository;
import org.example.be.entity.calendar.CalendarFeedToken;
import org.example.be.repository.calendar.CalendarFeedTokenRepository;
import org.example.be.dto.classroom.ClassroomDtos.SessionResponse;
import org.example.be.entity.classroom.ClassSession;
import org.example.be.service.classroom.SessionService;
import org.example.be.config.EduscribProperties;
import org.example.be.exception.ApiException;
import org.example.be.util.SecureTokens;
import org.example.be.dto.portal.PortalDtos.StudentSessionResponse;
import org.example.be.service.portal.StudentPortalService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Secret iCal link (Google Calendar / Apple Calendar "subscribe by URL", no OAuth needed).
 * Teachers get all their sessions, students the sessions of all their classes; 30 days back, 8 weeks ahead.
 */
@Service
@RequiredArgsConstructor
public class CalendarFeedService {

    public record FeedStatus(boolean active, Instant createdAt, String url) {
    }

    private final CalendarFeedTokenRepository tokenRepository;
    private final UserRepository userRepository;
    private final SessionService sessionService;
    private final StudentPortalService portalService;
    private final EduscribProperties properties;

    /** Whether the user has an active feed link; the raw URL cannot be recovered after creation. */
    @Transactional(readOnly = true)
    public FeedStatus status(Long userId) {
        return tokenRepository.findByUserIdAndRevokedAtIsNull(userId)
                .map(t -> new FeedStatus(true, t.getCreatedAt(), null))
                .orElse(new FeedStatus(false, null, null));
    }

    /** Creates a new link and revokes the old one (the URL is returned only here). */
    @Transactional
    public FeedStatus rotate(Long userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> ApiException.notFound("tài khoản"));
        if (user.getRole() == UserRole.ADMIN) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Quản trị viên không có lịch học");
        }
        revokeCurrent(userId);
        tokenRepository.flush();
        String raw = SecureTokens.randomUrlToken();
        CalendarFeedToken token = new CalendarFeedToken();
        token.setUserId(userId);
        token.setTokenHash(SecureTokens.sha256Hex(raw));
        tokenRepository.save(token);
        return new FeedStatus(true, Instant.now(), feedUrl(raw));
    }

    /** Revokes the user's active feed link. */
    @Transactional
    public void revoke(Long userId) {
        revokeCurrent(userId);
    }

    /** Marks the current feed token (if any) as revoked. */
    private void revokeCurrent(Long userId) {
        tokenRepository.findByUserIdAndRevokedAtIsNull(userId).ifPresent(t -> t.setRevokedAt(Instant.now()));
    }

    /**
     * Renders the iCal feed for a secret token: sessions from 30 days ago to 8 weeks ahead (teaching schedule for
     * teachers, class schedule for students); 404 for unknown or revoked tokens.
     */
    @Transactional(readOnly = true)
    public String ics(String rawToken) {
        CalendarFeedToken token = tokenRepository.findByTokenHashAndRevokedAtIsNull(SecureTokens.sha256Hex(rawToken))
                .orElseThrow(() -> ApiException.notFound("lịch"));
        User user = userRepository.findById(token.getUserId()).filter(u -> u.getDeletedAt() == null)
                .orElseThrow(() -> ApiException.notFound("lịch"));
        Instant from = Instant.now().minus(30, ChronoUnit.DAYS);
        Instant to = Instant.now().plus(8 * 7, ChronoUnit.DAYS);
        IcsWriter ics = new IcsWriter(user.getRole() == UserRole.TEACHER ? "EduScrib – Lịch dạy" : "EduScrib – Lịch học");
        if (user.getRole() == UserRole.TEACHER) {
            for (SessionResponse s : sessionService.teacherSessions(user.getId(), from, to)) {
                ics.event("session-" + s.id() + "@eduscrib", s.startsAt(), s.endsAt(), s.className(),
                        description(s.lessonTopic(), s.location(), s.meetingUrl()), place(s.location(), s.meetingUrl()),
                        s.sessionStatus() == ClassSession.Status.CANCELLED, s.startsAt());
            }
        } else {
            for (StudentSessionResponse s : portalService.sessions(user.getId(), from, to)) {
                ics.event("session-" + s.id() + "@eduscrib", s.startsAt(), s.endsAt(),
                        s.className() + " · " + s.teacherName(), description(s.lessonTopic(), s.location(), s.meetingUrl()),
                        place(s.location(), s.meetingUrl()), s.sessionStatus() == ClassSession.Status.CANCELLED, s.startsAt());
            }
        }
        return ics.finish();
    }

    /** The API origin serves the feed; in dev the Vite proxy forwards /api so the app URL works too. */
    private String feedUrl(String raw) {
        return properties.appUrl().replaceAll("/+$", "") + "/api/v1/public/calendar/" + raw + ".ics";
    }

    /** Event location: the room when set, otherwise the meeting link. */
    private static String place(String location, String meetingUrl) {
        return location != null && !location.isBlank() ? location : meetingUrl;
    }

    /** Event description: lesson topic plus the meeting link when the room is used as location. */
    private static String description(String lessonTopic, String location, String meetingUrl) {
        StringBuilder text = new StringBuilder(lessonTopic == null ? "" : lessonTopic);
        if (location != null && !location.isBlank() && meetingUrl != null && !meetingUrl.isBlank()) {
            text.append(text.isEmpty() ? "" : "\n").append("Link học: ").append(meetingUrl);
        }
        return text.toString();
    }
}
