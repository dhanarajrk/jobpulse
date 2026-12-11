package com.jobpulse.notify;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Internal only: account-deletion purge from auth-service. */
@RestController
public class InternalSavedSearchController {

    private final SavedSearchService service;

    public InternalSavedSearchController(SavedSearchService service) {
        this.service = service;
    }

    @DeleteMapping("/internal/saved-searches")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void purge() {
        service.deleteAllForCurrentUser();
    }
}
