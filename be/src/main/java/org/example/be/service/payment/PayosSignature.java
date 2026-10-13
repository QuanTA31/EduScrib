package org.example.be.service.payment;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PayOS HMAC-SHA256 signatures (lower-case hex, checksum key as HMAC key): the payment-link request and the
 * {@code data} object of webhooks. Also builds the ≤ 9 character ASCII transfer description of tuition links.
 */
public final class PayosSignature {

    /** PayOS limits the description to 9 characters for bank accounts not linked through PayOS. */
    public static final int MAX_DESCRIPTION = 9;

    private static final Set<String> EMPTY_VALUES = Set.of("null", "undefined");
    private static final Pattern INVOICE_NUMBER = Pattern.compile("^([A-Za-z]+)-(\\d{4})-(\\d+)$");
    private static final JsonMapper JSON = JsonMapper.shared();

    /** Static helper; not instantiable. */
    private PayosSignature() {
    }

    /**
     * Signature of a create-payment-link request: HMAC of exactly
     * {@code amount=…&cancelUrl=…&description=…&orderCode=…&returnUrl=…} (raw values, no URL encoding).
     */
    public static String signCreateLink(long amount, String cancelUrl, String description, long orderCode, String returnUrl,
                                        String checksumKey) {
        String data = "amount=" + amount + "&cancelUrl=" + cancelUrl + "&description=" + description
                + "&orderCode=" + orderCode + "&returnUrl=" + returnUrl;
        return hmacHex(data, checksumKey);
    }

    /**
     * Canonical string of a webhook {@code data} object: keys sorted alphabetically, {@code key=value} joined by
     * {@code &}; null / "null" / "undefined" become empty, arrays (and nested objects) become JSON with sorted keys,
     * numbers keep their plain form (3000, not 3000.0). No URL encoding.
     */
    public static String dataString(JsonNode data) {
        if (data == null || !data.isObject()) {
            return "";
        }
        List<String> keys = new ArrayList<>(data.propertyNames());
        keys.sort(null);
        List<String> parts = new ArrayList<>(keys.size());
        for (String key : keys) {
            parts.add(key + "=" + valueString(data.get(key)));
        }
        return String.join("&", parts);
    }

    /** HMAC-SHA256 hex of {@link #dataString(JsonNode)}. */
    public static String signData(JsonNode data, String checksumKey) {
        return hmacHex(dataString(data), checksumKey);
    }

    /** Constant-time check of a webhook signature; false for a missing signature or key. */
    public static boolean verify(JsonNode data, String signature, String checksumKey) {
        if (signature == null || signature.isBlank() || checksumKey == null || checksumKey.isBlank() || data == null) {
            return false;
        }
        byte[] expected = signData(data, checksumKey).getBytes(StandardCharsets.US_ASCII);
        byte[] actual = signature.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expected, actual);
    }

    /**
     * Transfer description of a tuition link, at most 9 ASCII letters/digits: "HP-2026-0001" → "HP260001"; when the
     * number cannot be shortened enough → "ES" + the last 7 digits of the order code.
     */
    public static String tuitionDescription(String invoiceNumber, long orderCode) {
        String value = "";
        if (invoiceNumber != null) {
            Matcher matcher = INVOICE_NUMBER.matcher(invoiceNumber.trim());
            value = matcher.matches()
                    ? matcher.group(1) + matcher.group(2).substring(2) + matcher.group(3)
                    : invoiceNumber;
            value = value.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        }
        return value.isEmpty() || value.length() > MAX_DESCRIPTION ? fallbackDescription(orderCode) : value;
    }

    /** "ES" + order code modulo 10^7 (always ≤ 9 characters). */
    public static String fallbackDescription(long orderCode) {
        return "ES" + Math.floorMod(orderCode, 10_000_000L);
    }

    /** Lower-case hex HMAC-SHA256 of a UTF-8 message. */
    static String hmacHex(String message, String key) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    /** String form of one value of the data object (see {@link #dataString(JsonNode)}). */
    private static String valueString(JsonNode value) {
        if (value == null || value.isNull() || value.isMissingNode()) {
            return "";
        }
        if (value.isArray() || value.isObject()) {
            return JSON.writeValueAsString(sorted(value));
        }
        if (value.isNumber()) {
            return numberString(value);
        }
        String text = value.asString();
        return EMPTY_VALUES.contains(text) ? "" : text;
    }

    /** Integers as-is; decimals without trailing zeros, like JavaScript's String(number). */
    private static String numberString(JsonNode value) {
        if (value.isIntegralNumber()) {
            return value.bigIntegerValue().toString();
        }
        String plain = value.decimalValue().stripTrailingZeros().toPlainString();
        return plain.equals("0.0") ? "0" : plain;
    }

    /** Deep copy with object keys sorted alphabetically (for the JSON form of arrays). */
    private static JsonNode sorted(JsonNode node) {
        if (node.isObject()) {
            ObjectNode copy = JsonNodeFactory.instance.objectNode();
            List<Map.Entry<String, JsonNode>> entries = new ArrayList<>(node.properties());
            entries.sort(Map.Entry.comparingByKey());
            for (Map.Entry<String, JsonNode> entry : entries) {
                copy.set(entry.getKey(), sorted(entry.getValue()));
            }
            return copy;
        }
        if (node.isArray()) {
            ArrayNode copy = JsonNodeFactory.instance.arrayNode();
            for (JsonNode item : node.values()) {
                copy.add(sorted(item));
            }
            return copy;
        }
        return node;
    }
}
