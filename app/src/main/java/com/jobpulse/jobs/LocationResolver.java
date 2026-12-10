package com.jobpulse.jobs;

import com.jobpulse.resume.Locations;
import java.util.Locale;

/** Resolves location text against locations.json and the search country. */
public class LocationResolver {

    public record Resolved(String country, String state, String city, boolean resolved) {
    }

    private final Locations locations;

    public LocationResolver(Locations locations) {
        this.locations = locations;
    }

    public Resolved resolve(String text, String searchCountryCode) {
        Locations.ResolvedPlace place = locations.resolvePlace(text);
        if (place.country() != null) {
            return new Resolved(place.country(), place.state(), place.city(), true);
        }
        String countryName = locations.countryName(searchCountryCode);
        if (text != null && countryName != null
                && text.toLowerCase(Locale.ROOT).contains(countryName.toLowerCase(Locale.ROOT))) {
            return new Resolved(searchCountryCode, null, null, true);
        }
        if (JobSource.isRemote(text)) {
            return new Resolved(null, null, null, true);
        }
        return new Resolved(null, null, null, false);
    }
}
