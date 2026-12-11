package com.jobpulse.auth;

/** The presented token is missing, expired, revoked or was already rotated. Maps to 401. */
public class InvalidTokenException extends RuntimeException {

    public InvalidTokenException(String message) {
        super(message);
    }
}
