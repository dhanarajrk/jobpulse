package com.jobpulse.common.dto;

import java.util.List;

/** Full profile projection for rendering only (spec 14.3/C2): name, country and contact. Never sent to an AI provider. */
public record FullProfileDto(String fullName, String country, Contact contact) {

    public record Contact(String email, String phone, String location, List<Link> links) {
        public Contact {
            links = links == null ? List.of() : List.copyOf(links);
        }
    }

    public record Link(String label, String url) {
    }
}
