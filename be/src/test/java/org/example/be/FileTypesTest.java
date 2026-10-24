package org.example.be;

import org.example.be.util.FileTypes;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/** Unit tests for magic-byte sniffing and stored content-type rules (no Spring, no DB). */
class FileTypesTest {

    private static final String OCTET = "application/octet-stream";

    private static byte[] bytes(Object... parts) {
        byte[] out = new byte[parts.length];
        for (int i = 0; i < parts.length; i++) {
            out[i] = parts[i] instanceof Character c ? (byte) c.charValue() : (byte) ((Integer) parts[i]).intValue();
        }
        return out;
    }

    /** A real PNG signature is recognised. */
    @Test
    void sniffsPng() {
        assertThat(FileTypes.sniff(bytes(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0))).isEqualTo("image/png");
    }

    /** A JPEG SOI marker is recognised. */
    @Test
    void sniffsJpeg() {
        assertThat(FileTypes.sniff(bytes(0xFF, 0xD8, 0xFF, 0xE0, 0, 0))).isEqualTo("image/jpeg");
    }

    /** GIF87a and GIF89a are both recognised. */
    @Test
    void sniffsGifVersions() {
        assertThat(FileTypes.sniff("GIF87a....".getBytes(StandardCharsets.US_ASCII))).isEqualTo("image/gif");
        assertThat(FileTypes.sniff("GIF89a....".getBytes(StandardCharsets.US_ASCII))).isEqualTo("image/gif");
    }

    /** GIF with an unknown version number is not a GIF. */
    @Test
    void gifWithUnknownVersionIsOctetStream() {
        assertThat(FileTypes.sniff("GIF88a....".getBytes(StandardCharsets.US_ASCII))).isEqualTo(OCTET);
    }

    /** RIFF needs the WEBP marker at offset 8; a plain RIFF (e.g. WAV) is not an image. */
    @Test
    void webpNeedsWebpMarker() {
        assertThat(FileTypes.sniff("RIFF\0\0\0\0WEBPVP8 ".getBytes(StandardCharsets.ISO_8859_1))).isEqualTo("image/webp");
        assertThat(FileTypes.sniff("RIFF\0\0\0\0WAVEfmt ".getBytes(StandardCharsets.ISO_8859_1))).isEqualTo(OCTET);
        assertThat(FileTypes.sniff("RIFF\0\0\0\0WEB".getBytes(StandardCharsets.ISO_8859_1))).isEqualTo(OCTET);
    }

    /** The PDF header is recognised. */
    @Test
    void sniffsPdf() {
        assertThat(FileTypes.sniff("%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII))).isEqualTo("application/pdf");
    }

    /** Both ZIP local-file and end-of-central-directory signatures map to the zip type (OOXML is a zip). */
    @Test
    void sniffsZipSignatures() {
        assertThat(FileTypes.sniff(bytes('P', 'K', 0x03, 0x04, 0, 0))).isEqualTo(FileTypes.ZIP);
        assertThat(FileTypes.sniff(bytes('P', 'K', 0x05, 0x06, 0, 0))).isEqualTo(FileTypes.ZIP);
    }

    /** Empty, null and shorter-than-4-byte content is octet-stream. */
    @Test
    void emptyNullAndShortContentIsOctetStream() {
        assertThat(FileTypes.sniff(new byte[0])).isEqualTo(OCTET);
        assertThat(FileTypes.sniff(null)).isEqualTo(OCTET);
        assertThat(FileTypes.sniff(bytes(0x89, 'P', 'N'))).isEqualTo(OCTET);
        assertThat(FileTypes.sniff(bytes(0xFF, 0xD8, 0xFF))).isEqualTo(OCTET);
    }

    /** SVG and HTML content, even with a declared image type, is never sniffed as an inline-safe type. */
    @Test
    void svgAndHtmlAreOctetStream() {
        byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"><script>alert(1)</script></svg>".getBytes(StandardCharsets.UTF_8);
        byte[] html = "<!DOCTYPE html><html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8);
        assertThat(FileTypes.sniff(svg)).isEqualTo(OCTET);
        assertThat(FileTypes.sniff(html)).isEqualTo(OCTET);
        // stored type keeps the well-formed declared header for the icon only; the download path re-sniffs it
        assertThat(FileTypes.storedType(svg, "image/svg+xml")).isEqualTo("image/svg+xml");
        assertThat(FileTypes.storedType(html, "image/png")).isEqualTo("image/png");
        assertThat(FileTypes.isInlineSafe(FileTypes.sniff(html))).isFalse();
    }

    /** Only the sniffed inline whitelist is inline-safe; SVG, HTML, XML, ZIP and unknown types are not. */
    @Test
    void isInlineSafeOnlyForWhitelist() {
        assertThat(FileTypes.isInlineSafe("image/png")).isTrue();
        assertThat(FileTypes.isInlineSafe("image/jpeg")).isTrue();
        assertThat(FileTypes.isInlineSafe("image/gif")).isTrue();
        assertThat(FileTypes.isInlineSafe("image/webp")).isTrue();
        assertThat(FileTypes.isInlineSafe("application/pdf")).isTrue();
        assertThat(FileTypes.isInlineSafe("image/svg+xml")).isFalse();
        assertThat(FileTypes.isInlineSafe("text/html")).isFalse();
        assertThat(FileTypes.isInlineSafe("application/xml")).isFalse();
        assertThat(FileTypes.isInlineSafe(FileTypes.ZIP)).isFalse();
        assertThat(FileTypes.isInlineSafe(OCTET)).isFalse();
        assertThat(FileTypes.isInlineSafe(null)).isFalse();
    }

    /** A real image keeps its sniffed type regardless of the declared header. */
    @Test
    void storedTypeUsesSniffedTypeForKnownContent() {
        byte[] png = bytes(0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A);
        assertThat(FileTypes.storedType(png, "text/html")).isEqualTo("image/png");
        assertThat(FileTypes.storedType(png, null)).isEqualTo("image/png");
    }

    /** ZIP content with a valid declared OOXML type keeps the declared type (for the icon only). */
    @Test
    void storedTypeKeepsValidDeclaredOoxmlForZip() {
        byte[] zip = bytes('P', 'K', 0x03, 0x04, 0, 0);
        String docx = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        assertThat(FileTypes.storedType(zip, docx)).isEqualTo(docx);
    }

    /** Invalid declared types for unknown or ZIP content fall back to octet-stream. */
    @Test
    void storedTypeRejectsInvalidDeclaredType() {
        byte[] zip = bytes('P', 'K', 0x03, 0x04, 0, 0);
        byte[] unknown = "plain text without magic".getBytes(StandardCharsets.US_ASCII);
        String tooLong = "application/" + "a".repeat(150);
        for (byte[] content : new byte[][]{zip, unknown}) {
            assertThat(FileTypes.storedType(content, null)).isEqualTo(OCTET);
            assertThat(FileTypes.storedType(content, tooLong)).isEqualTo(OCTET);
            assertThat(FileTypes.storedType(content, "noslash")).isEqualTo(OCTET);
            assertThat(FileTypes.storedType(content, "application/x y")).isEqualTo(OCTET);
            assertThat(FileTypes.storedType(content, "application/<script>")).isEqualTo(OCTET);
            assertThat(FileTypes.storedType(content, "/pdf")).isEqualTo(OCTET);
        }
    }

    /** A declared type with surrounding spaces and upper case is normalised when it is valid. */
    @Test
    void storedTypeNormalisesValidDeclaredType() {
        byte[] unknown = "plain text without magic".getBytes(StandardCharsets.US_ASCII);
        assertThat(FileTypes.storedType(unknown, "  Application/X-Custom  ")).isEqualTo("application/x-custom");
    }
}
