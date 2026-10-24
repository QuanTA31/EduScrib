package org.example.be.util;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Detects file types from magic bytes so a client-declared Content-Type is never trusted. */
public final class FileTypes {

    public static final String OCTET_STREAM = "application/octet-stream";
    public static final String ZIP = "application/zip";

    /** Content types the browser may render inline (never SVG, HTML or XML). */
    private static final Set<String> INLINE_TYPES =
            Set.of("image/png", "image/jpeg", "image/gif", "image/webp", "application/pdf");

    private static final Pattern MIME_PATTERN = Pattern.compile("^[a-z0-9][a-z0-9!#$&^_.+-]{0,126}/[a-z0-9][a-z0-9!#$&^_.+-]{0,126}$");

    /** Static helper; not instantiable. */
    private FileTypes() {
    }

    /**
     * Sniffs the type from the leading bytes: PNG, JPEG, GIF, WEBP, PDF, ZIP (also OOXML containers).
     *
     * @return the detected MIME type, or {@code application/octet-stream} when unknown, empty or too short
     */
    public static String sniff(byte[] content) {
        if (content == null || content.length < 4) {
            return OCTET_STREAM;
        }
        if (startsWith(content, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
            return "image/png";
        }
        if (startsWith(content, 0xFF, 0xD8, 0xFF)) {
            return "image/jpeg";
        }
        if (startsWith(content, 'G', 'I', 'F', '8') && content.length >= 6 && (content[4] == '7' || content[4] == '9')
                && content[5] == 'a') {
            return "image/gif";
        }
        if (content.length >= 12 && startsWith(content, 'R', 'I', 'F', 'F') && content[8] == 'W' && content[9] == 'E'
                && content[10] == 'B' && content[11] == 'P') {
            return "image/webp";
        }
        if (startsWith(content, '%', 'P', 'D', 'F', '-')) {
            return "application/pdf";
        }
        if (startsWith(content, 'P', 'K', 0x03, 0x04) || startsWith(content, 'P', 'K', 0x05, 0x06)) {
            return ZIP;
        }
        return OCTET_STREAM;
    }

    /** True when the (already sniffed) type may be shown inline in the browser. */
    public static boolean isInlineSafe(String sniffedType) {
        return sniffedType != null && INLINE_TYPES.contains(sniffedType);
    }

    /**
     * Content type to store for an upload: the sniffed type when known; for ZIP/OOXML containers or unknown content
     * the client-declared type is kept only for display (icon) when it is well-formed, trimmed to 150 characters.
     */
    public static String storedType(byte[] content, String declared) {
        String sniffed = sniff(content);
        if (!sniffed.equals(ZIP) && !sniffed.equals(OCTET_STREAM)) {
            return sniffed;
        }
        if (declared == null) {
            return OCTET_STREAM;
        }
        String candidate = declared.trim().toLowerCase(Locale.ROOT);
        if (candidate.length() > 150 || !MIME_PATTERN.matcher(candidate).matches()) {
            return OCTET_STREAM;
        }
        return candidate;
    }

    /** Whether the content starts with the given byte values. */
    private static boolean startsWith(byte[] content, int... prefix) {
        if (content.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if ((content[i] & 0xFF) != prefix[i]) {
                return false;
            }
        }
        return true;
    }
}
