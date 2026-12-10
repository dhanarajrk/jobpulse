package com.jobpulse.jobs;

import java.util.UUID;

public class SearchNotFoundException extends RuntimeException {

    public SearchNotFoundException(UUID searchId) {
        super("Search not found: " + searchId);
    }
}
