package com.jobpulse.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class LocationsTest {

    private final Locations locations = new Locations(new ObjectMapper());

    @Test
    void resolvesNonIndianLocationLinesGenerically() {
        Locations.Resolved resolved = locations.resolve("Asha Rao\nAustin, Texas, USA\nSkills\nPython");

        assertThat(resolved.country()).isEqualTo("US");
        assertThat(resolved.preferredLocations()).contains("Austin");
    }

    @Test
    void resolvesPlaceOutsideIndia() {
        Locations.ResolvedPlace place = locations.resolvePlace("Dubai, UAE");

        assertThat(place.country()).isEqualTo("AE");
        assertThat(place.city()).contains("Dubai");
    }

    @Test
    void bareStateCodeIsNotReadAsCountry() {
        Locations.ResolvedPlace place = locations.resolvePlace("San Francisco, CA");

        assertThat(place.country()).isNull();
        assertThat(place.city()).contains("San Francisco");
        assertThat(place.state()).contains("CA");
    }

    @Test
    void stillResolvesIndianLocationsFromTheDictionary() {
        Locations.ResolvedPlace place = locations.resolvePlace("Bengaluru, Karnataka, India");

        assertThat(place.country()).isEqualTo("IN");
        assertThat(place.city()).contains("Bengaluru");
    }
}
