package org.example.be.service.payment;

import lombok.extern.slf4j.Slf4j;
import org.example.be.config.EduscribProperties;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

/**
 * PayOS merchant API over HTTP (RestClient on the JDK client, connect 5 s / read 10 s). Request and response bodies
 * are handled as JSON strings with Jackson; PayOS answers HTTP 200 even for errors, so {@code code} must be "00".
 * Keys are sent only in headers and never logged.
 */
@Slf4j
@Component
public class HttpPayosGateway implements PayosGateway {

    private static final int MAX_ERROR_LENGTH = 200;

    private final RestClient restClient;
    private final JsonMapper jsonMapper;

    /** Builds the HTTP client for the configured PayOS base URL. */
    public HttpPayosGateway(EduscribProperties properties, JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder().baseUrl(properties.payosApiBaseUrl()).requestFactory(factory).build();
    }

    /** Creates a signed payment link and returns its id and checkout URL. */
    @Override
    public CreatedLink createPaymentLink(Credentials credentials, CreateLinkCommand command) {
        ObjectNode body = jsonMapper.createObjectNode();
        body.put("orderCode", command.orderCode());
        body.put("amount", command.amount());
        body.put("description", command.description());
        body.put("cancelUrl", command.cancelUrl());
        body.put("returnUrl", command.returnUrl());
        if (command.expiredAt() != null) {
            body.put("expiredAt", command.expiredAt().getEpochSecond());
        }
        body.put("signature", PayosSignature.signCreateLink(command.amount(), command.cancelUrl(), command.description(),
                command.orderCode(), command.returnUrl(), credentials.checksumKey()));
        JsonNode data = call(credentials, HttpMethod.POST, "/v2/payment-requests", body);
        String checkoutUrl = data.path("checkoutUrl").asString("");
        if (checkoutUrl.isBlank()) {
            throw new PayosException("INVALID_RESPONSE", "PayOS không trả về link thanh toán");
        }
        return new CreatedLink(data.path("paymentLinkId").asString(""), checkoutUrl);
    }

    /** Reads status, amount and paid total of a link. */
    @Override
    public LinkInfo getPaymentLink(Credentials credentials, long orderCode) {
        JsonNode data = call(credentials, HttpMethod.GET, "/v2/payment-requests/" + orderCode, null);
        return new LinkInfo(data.path("status").asString(""), data.path("amount").asLong(0),
                data.path("amountPaid").asLong(0));
    }

    /** Cancels a link that has not been paid. */
    @Override
    public void cancelPaymentLink(Credentials credentials, long orderCode, String reason) {
        ObjectNode body = jsonMapper.createObjectNode();
        body.put("cancellationReason", reason);
        call(credentials, HttpMethod.POST, "/v2/payment-requests/" + orderCode + "/cancel", body);
    }

    /** Registers the webhook URL (PayOS sends a test request to it first). */
    @Override
    public void confirmWebhook(Credentials credentials, String webhookUrl) {
        ObjectNode body = jsonMapper.createObjectNode();
        body.put("webhookUrl", webhookUrl);
        call(credentials, HttpMethod.POST, "/confirm-webhook", body);
    }

    /**
     * Sends one request and returns the {@code data} object of a "00" answer.
     *
     * @throws PayosException HTTP_&lt;status&gt; for 4xx/5xx, NETWORK for I/O errors and timeouts, INVALID_RESPONSE for
     *                        a non-JSON body, or PayOS's own code and desc
     */
    private JsonNode call(Credentials credentials, HttpMethod method, String path, JsonNode body) {
        RawResponse raw;
        try {
            RestClient.RequestBodySpec request = restClient.method(method).uri(path)
                    .header("x-client-id", credentials.clientId())
                    .header("x-api-key", credentials.apiKey())
                    .accept(MediaType.APPLICATION_JSON);
            if (body != null) {
                request = request.contentType(MediaType.APPLICATION_JSON).body(jsonMapper.writeValueAsString(body));
            }
            raw = request.exchange((req, response) -> new RawResponse(response.getStatusCode().value(),
                    new String(response.getBody().readAllBytes(), StandardCharsets.UTF_8)));
        } catch (RestClientException e) {
            log.warn("PayOS {} {} failed: {}", method, path, e.getMessage());
            throw new PayosException("NETWORK", "Không kết nối được PayOS");
        }
        if (raw == null) {
            throw new PayosException("INVALID_RESPONSE", "PayOS không phản hồi");
        }
        JsonNode root;
        try {
            root = jsonMapper.readTree(raw.body());
        } catch (JacksonException e) {
            root = null;
        }
        if (raw.status() >= 400) {
            String desc = root != null ? root.path("desc").asString("") : "";
            throw new PayosException("HTTP_" + raw.status(), desc.isBlank() ? "PayOS trả lỗi HTTP " + raw.status() : truncate(desc));
        }
        if (root == null || !root.isObject()) {
            throw new PayosException("INVALID_RESPONSE", "Phản hồi PayOS không hợp lệ");
        }
        String code = root.path("code").asString("");
        if (!"00".equals(code)) {
            throw new PayosException(code.isBlank() ? "UNKNOWN" : code, truncate(root.path("desc").asString("Lỗi không xác định")));
        }
        return root.path("data");
    }

    /** Keeps error descriptions short. */
    private static String truncate(String value) {
        return value.length() > MAX_ERROR_LENGTH ? value.substring(0, MAX_ERROR_LENGTH) : value;
    }

    /** HTTP status and body text of a PayOS answer. */
    private record RawResponse(int status, String body) {
    }
}
