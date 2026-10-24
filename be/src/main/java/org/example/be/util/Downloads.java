package org.example.be.util;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.nio.charset.StandardCharsets;

/** File responses with a UTF-8 file name (Vietnamese names survive in every browser). */
public final class Downloads {

    public static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    /** Locks down any file response: no script execution, no MIME sniffing (images/PDF still render inline). */
    private static final String FILE_CSP = "default-src 'none'; img-src 'self' data:; style-src 'unsafe-inline'; sandbox";

    /** Static helper; not instantiable. */
    private Downloads() {
    }

    /** Response shown in the browser (e.g. PDF preview) with a UTF-8 file name. */
    public static ResponseEntity<byte[]> inline(byte[] body, MediaType type, String fileName) {
        return build(body, type, ContentDisposition.inline(), fileName);
    }

    /** Response downloaded as a file with a UTF-8 file name. */
    public static ResponseEntity<byte[]> attachment(byte[] body, MediaType type, String fileName) {
        return build(body, type, ContentDisposition.attachment(), fileName);
    }

    /** Builds a non-cacheable file response with nosniff and a sandboxing Content-Security-Policy. */
    private static ResponseEntity<byte[]> build(byte[] body, MediaType type, ContentDisposition.Builder disposition,
                                                String fileName) {
        return ResponseEntity.ok()
                .contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.filename(fileName, StandardCharsets.UTF_8).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("X-Content-Type-Options", "nosniff")
                .header("Content-Security-Policy", FILE_CSP)
                .body(body);
    }
}
