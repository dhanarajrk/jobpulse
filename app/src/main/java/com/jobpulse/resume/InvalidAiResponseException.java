package com.jobpulse.resume;

/** The provider answered, but not with JSON that matches the profile schema. */
public class InvalidAiResponseException extends RuntimeException {

    public InvalidAiResponseException(String message) {
        super(message);
    }
}
