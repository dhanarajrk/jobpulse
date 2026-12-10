package com.jobpulse.resume;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Cities and states from {@code locations.json}. The first city mentioned gives the state
 * and country; the file is shaped so other countries can be added later.
 */
@Component
public class Locations {

    public record City(String name, String state, String country) {
    }

    public record Resolved(String country, String state, List<String> preferredLocations) {
    }

    public record ResolvedPlace(String country, String state, String city) {
    }

    private record Place(String name, String state, String country, Pattern pattern) {
    }

    private static final Pattern REMOTE = Pattern.compile("(?i)\\bremote\\b");
    private static final String DEFAULT_COUNTRY = "IN";

    private final List<Place> cities;
    private final List<Place> states;
    private final Set<String> countryCodes;
    private final Map<String, String> countryNames;

    public Locations(ObjectMapper objectMapper) {
        JsonNode root = read(objectMapper);
        List<Place> loadedCities = new ArrayList<>();
        List<Place> loadedStates = new ArrayList<>();
        Set<String> loadedCountries = new LinkedHashSet<>();
        Map<String, String> names = new LinkedHashMap<>();
        for (JsonNode country : root.path("countries")) {
            String code = country.get("code").asText();
            loadedCountries.add(code.toUpperCase(Locale.ROOT));
            names.put(code.toUpperCase(Locale.ROOT), country.path("name").asText());
            for (JsonNode state : country.path("states")) {
                String name = state.asText();
                loadedStates.add(new Place(name, name, code, aliasPattern(List.of(name))));
            }
            for (JsonNode city : country.path("cities")) {
                List<String> aliases = new ArrayList<>();
                aliases.add(city.get("name").asText());
                city.path("aliases").forEach(alias -> aliases.add(alias.asText()));
                loadedCities.add(new Place(city.get("name").asText(), city.get("state").asText(), code,
                        aliasPattern(aliases)));
            }
        }
        this.cities = List.copyOf(loadedCities);
        this.states = List.copyOf(loadedStates);
        this.countryCodes = Set.copyOf(loadedCountries);
        this.countryNames = Map.copyOf(names);
    }

    public Resolved resolve(String text) {
        String value = text == null ? "" : text;
        List<Hit> hits = new ArrayList<>();
        for (Place city : cities) {
            Matcher matcher = city.pattern().matcher(value);
            if (matcher.find()) {
                hits.add(new Hit(matcher.start(), city));
            }
        }
        hits.sort(Comparator.comparingInt(Hit::position));
        Set<String> preferred = new LinkedHashSet<>();
        hits.forEach(hit -> preferred.add(hit.place().name()));

        String state = null;
        String country = DEFAULT_COUNTRY;
        if (!hits.isEmpty()) {
            state = hits.get(0).place().state();
            country = hits.get(0).place().country();
        } else {
            for (Place statePlace : states) {
                Matcher matcher = statePlace.pattern().matcher(value);
                if (matcher.find()) {
                    state = statePlace.name();
                    country = statePlace.country();
                    break;
                }
            }
        }
        if (REMOTE.matcher(value).find()) {
            preferred.add("Remote");
        }
        return new Resolved(country, state, List.copyOf(preferred));
    }

    /**
     * Resolves a location text strictly: no place matched means country is null
     * (unlike {@link #resolve(String)} which defaults to the search country).
     */
    public ResolvedPlace resolvePlace(String text) {
        String value = text == null ? "" : text;
        for (Place city : cities) {
            if (city.pattern().matcher(value).find()) {
                return new ResolvedPlace(city.country(), city.state(), city.name());
            }
        }
        for (Place statePlace : states) {
            if (statePlace.pattern().matcher(value).find()) {
                return new ResolvedPlace(statePlace.country(), statePlace.name(), null);
            }
        }
        return new ResolvedPlace(null, null, null);
    }

    public String countryName(String code) {
        if (code == null) {
            return null;
        }
        return countryNames.get(code.strip().toUpperCase(Locale.ROOT));
    }

    public boolean mentionsCity(String line) {
        for (Place city : cities) {
            if (city.pattern().matcher(line).find()) {
                return true;
            }
        }
        return false;
    }

    /** True when the code is a country in locations.json (ISO alpha-2, case-insensitive). */
    public boolean isCountry(String code) {
        return code != null && countryCodes.contains(code.strip().toUpperCase(Locale.ROOT));
    }

    public boolean isState(String country, String name) {
        return states.stream().anyMatch(place -> sameCountry(country, place.country()) && matches(place, name));
    }

    public boolean isCity(String country, String name) {
        return cities.stream().anyMatch(place -> sameCountry(country, place.country()) && matches(place, name));
    }

    private static boolean sameCountry(String country, String placeCountry) {
        return country != null && country.equalsIgnoreCase(placeCountry);
    }

    private static boolean matches(Place place, String value) {
        return value != null && !value.isBlank() && place.pattern().matcher(value.strip()).matches();
    }

    private record Hit(int position, Place place) {
    }

    private static JsonNode read(ObjectMapper objectMapper) {
        try (InputStream in = new ClassPathResource("locations.json").getInputStream()) {
            return objectMapper.readTree(in);
        } catch (IOException e) {
            throw new UncheckedIOException("locations.json could not be read", e);
        }
    }

    private static Pattern aliasPattern(List<String> names) {
        List<String> quoted = names.stream().map(Pattern::quote).toList();
        return Pattern.compile("(?i)(?<![A-Za-z0-9])(?:" + String.join("|", quoted) + ")(?![A-Za-z0-9])");
    }
}
