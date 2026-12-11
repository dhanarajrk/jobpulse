package com.jobpulse.notify;

public class InvalidUnsubscribeTokenException extends RuntimeException {

    public InvalidUnsubscribeTokenException() {
        super("This unsubscribe link is invalid or has expired.");
    }
}
