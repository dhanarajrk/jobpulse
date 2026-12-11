package com.jobpulse.jobs;

/** A pre-filtered portal search URL (spec 9.3C): shown to the user, never fetched by us. */
public record PortalLink(String portal, String url) {
}
