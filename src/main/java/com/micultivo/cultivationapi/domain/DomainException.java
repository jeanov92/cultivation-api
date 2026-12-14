package com.micultivo.cultivationapi.domain;

import org.springframework.http.HttpStatus;

public class DomainException extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    public DomainException(String code, String message) {
        this(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }

    public DomainException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public static DomainException missing(String resource) {
        return new DomainException(HttpStatus.NOT_FOUND, "NOT_FOUND", resource + " not found.");
    }

    public static DomainException conflict(String message) {
        return new DomainException(HttpStatus.CONFLICT, "CONFLICT", message);
    }

    public HttpStatus status() { return status; }
    public String code() { return code; }
}
