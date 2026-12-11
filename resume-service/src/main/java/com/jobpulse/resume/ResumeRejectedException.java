package com.jobpulse.resume;

import org.springframework.http.HttpStatus;

/** An upload that cannot be processed. The status becomes the RFC 7807 response status. */
public class ResumeRejectedException extends RuntimeException {

    private final HttpStatus status;

    public ResumeRejectedException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
