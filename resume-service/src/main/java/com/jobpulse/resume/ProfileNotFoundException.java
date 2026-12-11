package com.jobpulse.resume;

import java.util.UUID;

/** Thrown for a missing profile and for one owned by someone else, so both look the same. */
public class ProfileNotFoundException extends RuntimeException {

    public ProfileNotFoundException(UUID id) {
        super("Profile " + id + " was not found.");
    }
}
