package org.example.be.service.payment;

import lombok.Getter;

/**
 * PayOS refused or could not process a request. {@code code} is PayOS's own code (anything but "00"), or
 * "HTTP_&lt;status&gt;", "NETWORK", "INVALID_RESPONSE" for transport problems; {@code desc} is a human-readable reason.
 */
@Getter
public class PayosException extends RuntimeException {

    private final String code;
    private final String desc;

    /** Creates the exception from PayOS's code and description. */
    public PayosException(String code, String desc) {
        super("PayOS " + code + ": " + desc);
        this.code = code;
        this.desc = desc;
    }
}
