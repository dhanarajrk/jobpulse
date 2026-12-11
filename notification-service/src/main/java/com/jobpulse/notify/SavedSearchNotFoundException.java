package com.jobpulse.notify;

import java.util.UUID;

public class SavedSearchNotFoundException extends RuntimeException {

    public SavedSearchNotFoundException(UUID id) {
        super("Saved search not found: " + id);
    }
}
