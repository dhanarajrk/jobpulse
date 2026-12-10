package com.jobpulse.resume;

/** A profile that parsed as JSON but breaks the section 7.1 contract. */
public class ProfileValidationException extends RuntimeException {

    public ProfileValidationException(String message) {
        super(message);
    }
}
