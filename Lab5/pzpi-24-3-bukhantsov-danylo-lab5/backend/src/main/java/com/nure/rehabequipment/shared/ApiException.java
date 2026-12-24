package com.nure.rehabequipment.shared;

import org.springframework.http.HttpStatus;

public class ApiException extends RuntimeException {
    public final HttpStatus status;
    public final String code;

    public ApiException(HttpStatus status, String code, String detail) {
        super(detail);
        this.status = status;
        this.code = code;
    }

    public static ApiException missing() {
        return new ApiException(
                HttpStatus.NOT_FOUND, "not_found", "The requested resource does not exist.");
    }

    public static ApiException conflict(String code, String detail) {
        return new ApiException(HttpStatus.CONFLICT, code, detail);
    }

    public static ApiException bad(String detail) {
        return new ApiException(HttpStatus.BAD_REQUEST, "invalid_request", detail);
    }

    public static ApiException denied() {
        return new ApiException(
                HttpStatus.FORBIDDEN,
                "forbidden",
                "This operation requires additional permission.");
    }

    public static ApiException unauthenticated() {
        return new ApiException(
                HttpStatus.UNAUTHORIZED, "unauthorized", "Valid credentials are required.");
    }
}
