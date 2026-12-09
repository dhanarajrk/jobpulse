package com.jobpulse.resume;

import java.util.List;

/** Contact data extracted from the raw resume before PII stripping. Never sent to a model. */
public record Contact(String email, String phone, String location, List<Link> links) {

    public Contact {
        links = links == null ? List.of() : List.copyOf(links);
    }
}
