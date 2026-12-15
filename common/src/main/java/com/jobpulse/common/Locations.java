package com.jobpulse.common;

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

    // Country names/aliases outside locations.json (currently India-only): a resume or job
    // mentioning "Austin, Texas, USA" or "Dubai, UAE" still resolves country and city.
    private static final Map<String, String> COUNTRY_BY_ALIAS = Map.ofEntries(
            Map.entry("india", "IN"), Map.entry("united states", "US"), Map.entry("usa", "US"),
            Map.entry("america", "US"), Map.entry("united kingdom", "GB"), Map.entry("uk", "GB"),
            Map.entry("england", "GB"), Map.entry("great britain", "GB"), Map.entry("canada", "CA"),
            Map.entry("australia", "AU"), Map.entry("germany", "DE"), Map.entry("france", "FR"),
            Map.entry("netherlands", "NL"), Map.entry("singapore", "SG"),
            Map.entry("united arab emirates", "AE"), Map.entry("uae", "AE"),
            Map.entry("saudi arabia", "SA"), Map.entry("qatar", "QA"), Map.entry("kuwait", "KW"),
            Map.entry("oman", "OM"), Map.entry("bahrain", "BH"), Map.entry("malaysia", "MY"),
            Map.entry("indonesia", "ID"), Map.entry("philippines", "PH"), Map.entry("vietnam", "VN"),
            Map.entry("thailand", "TH"), Map.entry("japan", "JP"), Map.entry("south korea", "KR"),
            Map.entry("korea", "KR"), Map.entry("china", "CN"), Map.entry("hong kong", "HK"),
            Map.entry("taiwan", "TW"), Map.entry("new zealand", "NZ"), Map.entry("ireland", "IE"),
            Map.entry("switzerland", "CH"), Map.entry("sweden", "SE"), Map.entry("norway", "NO"),
            Map.entry("denmark", "DK"), Map.entry("finland", "FI"), Map.entry("poland", "PL"),
            Map.entry("spain", "ES"), Map.entry("italy", "IT"), Map.entry("portugal", "PT"),
            Map.entry("austria", "AT"), Map.entry("belgium", "BE"), Map.entry("israel", "IL"),
            Map.entry("turkey", "TR"), Map.entry("turkiye", "TR"), Map.entry("south africa", "ZA"),
            Map.entry("nigeria", "NG"), Map.entry("kenya", "KE"), Map.entry("egypt", "EG"),
            Map.entry("brazil", "BR"), Map.entry("mexico", "MX"), Map.entry("argentina", "AR"),
            Map.entry("chile", "CL"), Map.entry("colombia", "CO"), Map.entry("peru", "PE"),
            Map.entry("pakistan", "PK"), Map.entry("bangladesh", "BD"), Map.entry("sri lanka", "LK"),
            Map.entry("nepal", "NP"));
    private static final Set<String> GENERIC_COUNTRY_CODES =
            Set.copyOf(new LinkedHashSet<>(COUNTRY_BY_ALIAS.values()));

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
        if (hits.isEmpty() && state == null) {
            ResolvedPlace generic = genericPlace(value);
            if (generic.city() != null) {
                preferred.add(generic.city());
            }
            if (generic.country() != null || generic.city() != null) {
                state = generic.state();
                country = generic.country();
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
        return genericPlace(value);
    }

    public String countryName(String code) {
        if (code == null) {
            return null;
        }
        String upper = code.strip().toUpperCase(Locale.ROOT);
        String name = countryNames.get(upper);
        if (name != null) {
            return name;
        }
        // Longest known alias reads best ("united states" over "usa"/"us").
        String longest = null;
        for (Map.Entry<String, String> entry : COUNTRY_BY_ALIAS.entrySet()) {
            if (entry.getValue().equals(upper)
                    && (longest == null || entry.getKey().length() > longest.length())) {
                longest = entry.getKey();
            }
        }
        return longest == null ? null
                : Character.toUpperCase(longest.charAt(0)) + longest.substring(1);
    }

    public boolean mentionsCity(String line) {
        for (Place city : cities) {
            if (city.pattern().matcher(line).find()) {
                return true;
            }
        }
        return false;
    }

    /** True for ISO alpha-2 codes in locations.json or the generic country alias map. */
    public boolean isCountry(String code) {
        if (code == null) {
            return false;
        }
        String upper = code.strip().toUpperCase(Locale.ROOT);
        return countryCodes.contains(upper) || GENERIC_COUNTRY_CODES.contains(upper);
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

    /**
     * Generic worldwide fallback when the dictionary has no hit: a pure "City, State, Country"
     * line (optionally with a postal code or street prefix), else a city-like line plus any
     * country mention, else a country mention alone.
     */
    private static ResolvedPlace genericPlace(String value) {
        ResolvedPlace cityOnly = null;
        for (String line : value.split("\\R")) {
            List<String> parts = locationParts(line);
            if (parts == null) {
                continue;
            }
            String code = countryCodeOf(parts.get(parts.size() - 1), parts.size() >= 3);
            boolean street = line.strip().matches("^\\d+\\s.*") && parts.size() > 2;
            int cityIndex = street ? 1 : 0;
            if (code != null) {
                return new ResolvedPlace(code, middle(parts, cityIndex + 1, parts.size() - 1),
                        parts.get(cityIndex));
            }
            if (cityOnly == null) {
                cityOnly = new ResolvedPlace(null, middle(parts, cityIndex + 1, parts.size()),
                        parts.get(cityIndex));
            }
        }
        String mentioned = mentionedCountry(value);
        if (cityOnly != null) {
            return new ResolvedPlace(mentioned, cityOnly.state(), cityOnly.city());
        }
        return new ResolvedPlace(mentioned, null, null);
    }

    /** Cleaned comma segments of a pure location line, or null when the line is not one. */
    private static List<String> locationParts(String line) {
        String clean = line.strip();
        if (clean.length() > 70 || !clean.contains(",") || clean.contains("@")
                || clean.toLowerCase(Locale.ROOT).contains("http")) {
            return null;
        }
        List<String> parts = new ArrayList<>();
        for (String raw : clean.split(",")) {
            String part = raw.strip()
                    .replaceAll("(?i)\\s+[A-Z]{1,2}\\d[A-Z0-9]?\\s*\\d[A-Z]{2}\\s*$", "")
                    .replaceAll("\\s+\\d{4,6}(-\\d{4})?\\s*$", "")
                    .replaceAll("^\\d+\\s+", "")
                    .strip();
            if (!part.isEmpty()) {
                parts.add(part);
            }
        }
        if (parts.size() < 2 || parts.size() > 4) {
            return null;
        }
        for (int i = 0; i < parts.size(); i++) {
            String part = parts.get(i);
            // A street-address first segment ("123 Main St") shifts the city one segment right.
            if (i == 0 && parts.size() > 2 && part.split("\\s+").length > 3) {
                continue;
            }
            if (part.length() < 2 || part.length() > 30 || part.split("\\s+").length > 4
                    || !part.matches("[A-Za-z][A-Za-z .'-]*")) {
                return null;
            }
        }
        return parts;
    }

    private static String middle(List<String> parts, int from, int to) {
        return to > from ? String.join(", ", parts.subList(from, to)) : null;
    }

    private static String countryCodeOf(String segment, boolean bareCodeIsCountry) {
        String lower = segment.strip().toLowerCase(Locale.ROOT);
        String code = COUNTRY_BY_ALIAS.get(lower);
        if (code != null) {
            return code;
        }
        // A bare 2-letter last segment is a country only after a state segment
        // ("Toronto, Ontario, CA"); in "San Francisco, CA" it is the state, not Canada.
        if (!bareCodeIsCountry) {
            return null;
        }
        String upper = lower.toUpperCase(Locale.ROOT);
        return upper.length() == 2 && GENERIC_COUNTRY_CODES.contains(upper) ? upper : null;
    }

    private static String mentionedCountry(String value) {
        String lower = value.toLowerCase(Locale.ROOT);
        String best = null;
        int bestIndex = Integer.MAX_VALUE;
        for (Map.Entry<String, String> entry : COUNTRY_BY_ALIAS.entrySet()) {
            int index = wordIndex(lower, entry.getKey());
            if (index >= 0 && index < bestIndex) {
                bestIndex = index;
                best = entry.getValue();
            }
        }
        return best;
    }

    private static int wordIndex(String text, String phrase) {
        for (int index = text.indexOf(phrase); index >= 0; index = text.indexOf(phrase, index + 1)) {
            boolean before = index == 0 || !Character.isLetterOrDigit(text.charAt(index - 1));
            int after = index + phrase.length();
            boolean following = after == text.length() || !Character.isLetterOrDigit(text.charAt(after));
            if (before && following) {
                return index;
            }
        }
        return -1;
    }

    private static Pattern aliasPattern(List<String> names) {
        List<String> quoted = names.stream().map(Pattern::quote).toList();
        return Pattern.compile("(?i)(?<![A-Za-z0-9])(?:" + String.join("|", quoted) + ")(?![A-Za-z0-9])");
    }
}
