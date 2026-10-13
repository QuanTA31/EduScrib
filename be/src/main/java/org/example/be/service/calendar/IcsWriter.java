package org.example.be.service.calendar;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/** Minimal RFC 5545 writer: CRLF lines, 75-octet folding, text escaping, UTC times. */
public final class IcsWriter {

    private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);

    private final StringBuilder out = new StringBuilder();

    /** Starts a VCALENDAR with name, Vietnam time zone and a 1-hour refresh hint. */
    public IcsWriter(String calendarName) {
        line("BEGIN:VCALENDAR");
        line("VERSION:2.0");
        line("PRODID:-//EduScrib//Lich hoc//VI");
        line("CALSCALE:GREGORIAN");
        line("METHOD:PUBLISH");
        property("X-WR-CALNAME", calendarName);
        line("X-WR-TIMEZONE:Asia/Ho_Chi_Minh");
        line("REFRESH-INTERVAL;VALUE=DURATION:PT1H");
        line("X-PUBLISHED-TTL:PT1H");
    }

    /**
     * Appends one VEVENT; cancelled sessions are prefixed and marked CANCELLED, http locations also become the event
     * URL.
     */
    public IcsWriter event(String uid, Instant start, Instant end, String summary, String description, String location,
                           boolean cancelled, Instant lastModified) {
        line("BEGIN:VEVENT");
        line("UID:" + uid);
        line("DTSTAMP:" + UTC.format(lastModified));
        line("LAST-MODIFIED:" + UTC.format(lastModified));
        line("DTSTART:" + UTC.format(start));
        line("DTEND:" + UTC.format(end));
        property("SUMMARY", cancelled ? "[Đã huỷ] " + summary : summary);
        if (description != null && !description.isBlank()) {
            property("DESCRIPTION", description);
        }
        if (location != null && !location.isBlank()) {
            property("LOCATION", location);
            if (location.startsWith("http")) {
                line("URL:" + location);
            }
        }
        line("STATUS:" + (cancelled ? "CANCELLED" : "CONFIRMED"));
        line("END:VEVENT");
        return this;
    }

    /** Closes the calendar and returns the iCal text. */
    public String finish() {
        line("END:VCALENDAR");
        return out.toString();
    }

    /** Appends a property with iCal text escaping. */
    private void property(String name, String value) {
        line(name + ":" + value.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\n", "\\n"));
    }

    /** Folds lines longer than 75 octets (continuation lines start with a space). */
    private void line(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= 75) {
            out.append(text).append("\r\n");
            return;
        }
        int octets = 0;
        StringBuilder current = new StringBuilder();
        boolean first = true;
        for (int i = 0; i < text.length(); ) {
            int codePoint = text.codePointAt(i);
            int size = new String(Character.toChars(codePoint)).getBytes(StandardCharsets.UTF_8).length;
            int limit = first ? 75 : 74;
            if (octets + size > limit) {
                out.append(first ? "" : " ").append(current).append("\r\n");
                current.setLength(0);
                octets = 0;
                first = false;
            }
            current.appendCodePoint(codePoint);
            octets += size;
            i += Character.charCount(codePoint);
        }
        out.append(first ? "" : " ").append(current).append("\r\n");
    }
}
