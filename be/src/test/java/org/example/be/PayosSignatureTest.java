package org.example.be;

import org.example.be.service.payment.PayosSignature;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;

/** Pure unit tests of the PayOS HMAC signatures; expected values are computed independently with javax.crypto. */
class PayosSignatureTest {

    private static final String KEY = "unit-test-checksum-key";
    private static final JsonMapper JSON = JsonMapper.shared();

    /** Sample webhook data of the PayOS docs (empty strings, a null and a number included). */
    private static final String SAMPLE = """
            {"orderCode":123,"amount":3000,"description":"VQRIO123","accountNumber":"12345678",
             "reference":"TF230204212323","transactionDateTime":"2023-02-04 18:25:00","currency":"VND",
             "paymentLinkId":"124c33293c43417ab7879e14c8d9eb18","code":"00","desc":"Thành công",
             "counterAccountBankId":"","counterAccountBankName":null,"counterAccountName":"",
             "counterAccountNumber":"","virtualAccountName":"","virtualAccountNumber":""}""";

    /** Independent HMAC-SHA256 hex implementation used as the oracle. */
    private static String hmac(String message, String key) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
    }

    /** The create-link signature covers exactly the five fields in alphabetical order with raw values. */
    @Test
    void createLinkSignatureMatchesIndependentHmac() throws Exception {
        String expected = hmac("amount=10000&cancelUrl=https://a/c&description=HP260001&orderCode=1000000001"
                + "&returnUrl=https://a/r", KEY);
        assertThat(PayosSignature.signCreateLink(10000, "https://a/c", "HP260001", 1000000001L, "https://a/r", KEY))
                .isEqualTo(expected);
    }

    /** The canonical data string is sorted, null becomes empty and numbers are plain; its HMAC matches. */
    @Test
    void dataStringIsSortedWithNullAsEmptyAndSignatureMatches() throws Exception {
        JsonNode data = JSON.readTree(SAMPLE);
        String expected = "accountNumber=12345678&amount=3000&code=00&counterAccountBankId=&counterAccountBankName="
                + "&counterAccountName=&counterAccountNumber=&currency=VND&desc=Thành công&description=VQRIO123"
                + "&orderCode=123&paymentLinkId=124c33293c43417ab7879e14c8d9eb18&reference=TF230204212323"
                + "&transactionDateTime=2023-02-04 18:25:00&virtualAccountName=&virtualAccountNumber=";
        assertThat(PayosSignature.dataString(data)).isEqualTo(expected);
        assertThat(PayosSignature.signData(data, KEY)).isEqualTo(hmac(expected, KEY));
    }

    /** Null / "null" / "undefined" values and decimals are normalised like the PayOS reference implementation. */
    @Test
    void nullLikeValuesAndDecimalsAreNormalised() throws Exception {
        JsonNode data = JSON.readTree("{\"b\":\"undefined\",\"a\":\"null\",\"c\":3000.0,\"d\":[{\"z\":1,\"y\":2}]}");
        assertThat(PayosSignature.dataString(data)).isEqualTo("a=&b=&c=3000&d=[{\"y\":2,\"z\":1}]");
    }

    /** verify accepts the right signature and rejects tampering, a wrong key and missing signatures. */
    @Test
    void verifyAcceptsOnlyTheRightSignature() throws Exception {
        JsonNode data = JSON.readTree(SAMPLE);
        String signature = PayosSignature.signData(data, KEY);
        assertThat(PayosSignature.verify(data, signature, KEY)).isTrue();

        JsonNode tampered = JSON.readTree(SAMPLE.replace("\"amount\":3000", "\"amount\":1"));
        assertThat(PayosSignature.verify(tampered, signature, KEY)).isFalse();
        assertThat(PayosSignature.verify(data, signature, "another-key")).isFalse();
        assertThat(PayosSignature.verify(data, null, KEY)).isFalse();
        assertThat(PayosSignature.verify(data, "", KEY)).isFalse();
    }

    /** Tuition descriptions are short ASCII (HP-2026-0001 becomes HP260001) and never exceed 9 characters. */
    @Test
    void tuitionDescriptionStaysWithinNineAsciiCharacters() {
        assertThat(PayosSignature.tuitionDescription("HP-2026-0001", 1000000001L)).isEqualTo("HP260001");
        String longNumber = PayosSignature.tuitionDescription("HOCPHI-2026-123456789", 1000000007L);
        assertThat(longNumber).hasSizeLessThanOrEqualTo(9).matches("[A-Za-z0-9]+").startsWith("ES");
        assertThat(PayosSignature.tuitionDescription(null, 1000000007L)).hasSizeLessThanOrEqualTo(9);
        assertThat(PayosSignature.tuitionDescription("Học phí tháng", 5L)).matches("[A-Za-z0-9]{1,9}");
    }
}
