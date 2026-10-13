package org.example.be.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/** Business error whose message is shown to the user (Vietnamese). */
@Getter
public class ApiException extends RuntimeException {

    private final HttpStatus status;

    /** Error with an HTTP status and a Vietnamese message shown to the user. */
    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    /** 404 "Không tìm thấy ..." — also used for resources of other tenants. */
    public static ApiException notFound(String what) {
        return new ApiException(HttpStatus.NOT_FOUND, "Không tìm thấy " + what);
    }

    /** 400 with the given message. */
    public static ApiException badRequest(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, message);
    }

    /** 409 with the given message. */
    public static ApiException conflict(String message) {
        return new ApiException(HttpStatus.CONFLICT, message);
    }

    /** 403 with a generic message. */
    public static ApiException forbidden() {
        return new ApiException(HttpStatus.FORBIDDEN, "Bạn không có quyền thực hiện thao tác này");
    }
}
