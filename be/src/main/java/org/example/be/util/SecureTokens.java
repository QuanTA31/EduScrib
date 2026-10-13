package org.example.be.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

public final class SecureTokens {

    /** Readable alphabet without 0/O/1/I/L/5/S/8/B to avoid typos by young students. */
    private static final String READABLE_ALPHABET = "ACDEFGHJKMNPQRTUVWXY234679";
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Static helper; not instantiable. */
    private SecureTokens() {
    }

    /** 256-bit random URL-safe token. */
    public static String randomUrlToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** Random code from an alphabet without look-alike characters. */
    public static String readableCode(int length) {
        StringBuilder code = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            code.append(READABLE_ALPHABET.charAt(RANDOM.nextInt(READABLE_ALPHABET.length())));
        }
        return code.toString();
    }

    /** Hex SHA-256 of a string (tokens are stored only as hashes). */
    public static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
