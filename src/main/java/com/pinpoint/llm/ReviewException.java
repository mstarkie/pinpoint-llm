package com.pinpoint.llm;

import org.springframework.http.HttpStatus;

public class ReviewException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    private final HttpStatus status;

    public ReviewException(HttpStatus status, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public HttpStatus status() { return status; }
}
