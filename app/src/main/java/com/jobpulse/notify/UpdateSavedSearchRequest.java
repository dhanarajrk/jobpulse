package com.jobpulse.notify;

/** Both fields optional: null means "leave unchanged" (rename or pause/resume, spec 21.2). */
public record UpdateSavedSearchRequest(String name, Boolean digestEnabled) {
}
