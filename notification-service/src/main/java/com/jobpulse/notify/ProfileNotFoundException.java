package com.jobpulse.notify;

import java.util.UUID;

/** Thrown when resume-service has no such profile for this user (its 404 is relayed unchanged). */
public class ProfileNotFoundException extends RuntimeException {

    public ProfileNotFoundException(UUID id) {
        super("Profile " + id + " was not found.");
    }
}
