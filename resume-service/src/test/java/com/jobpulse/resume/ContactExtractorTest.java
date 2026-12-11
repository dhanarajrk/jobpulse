package com.jobpulse.resume;

import com.jobpulse.common.Locations;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Test;

class ContactExtractorTest {

    private final ContactExtractor extractor = new ContactExtractor(new Locations(new ObjectMapper()));

    @Test
    void extractsEmailPhoneLocationAndLinks() {
        Contact contact = extractor.extract("""
                Priya Sharma
                priya@example.com | +91 98765 43210
                Bengaluru, Karnataka
                github.com/priyasharma
                linkedin.com/in/priyasharma
                """);

        assertThat(contact.email()).isEqualTo("priya@example.com");
        assertThat(contact.phone()).contains("98765");
        assertThat(contact.location()).contains("Bengaluru");
        assertThat(labels(contact)).contains("GitHub", "LinkedIn");
        assertThat(contact.links()).allSatisfy(link -> assertThat(link.url()).startsWith("https://"));
    }

    @Test
    void returnsEmptyContactWhenNothingIsFound() {
        Contact contact = extractor.extract("Java developer");

        assertThat(contact.email()).isNull();
        assertThat(contact.phone()).isNull();
        assertThat(contact.links()).isEmpty();
    }

    private static List<String> labels(Contact contact) {
        return contact.links().stream().map(Link::label).toList();
    }
}
