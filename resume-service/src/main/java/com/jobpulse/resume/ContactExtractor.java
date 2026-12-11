package com.jobpulse.resume;

import com.jobpulse.common.Locations;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Pulls email, phone, links and the location line out of the raw text, before PII stripping.
 * The result is stored with the profile and never sent to an LLM.
 */
@Component
public class ContactExtractor {

    private static final Pattern EMAIL = Pattern.compile("(?i)\\b[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+\\b");
    private static final Pattern URL = Pattern.compile(
            "(?i)\\b(?:https?://|www\\.)\\S+|\\b(?:[\\w-]+\\.)+(?:com|in|io|org|net|dev|me|co|ai)(?:/\\S*)?");
    private static final Pattern PHONE = Pattern.compile("(?<![\\w+])\\+?\\d(?:[ \\t().-]*\\d){8,}(?![\\w])");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private final Locations locations;

    public ContactExtractor(Locations locations) {
        this.locations = locations;
    }

    public Contact extract(String raw) {
        if (raw == null || raw.isBlank()) {
            return new Contact(null, null, null, List.of());
        }
        String email = first(EMAIL.matcher(raw));
        String phone = phone(raw);
        List<Link> links = links(EMAIL.matcher(raw).replaceAll(" "));
        String location = location(raw);
        return new Contact(email, phone, location, links);
    }

    private static String first(Matcher matcher) {
        return matcher.find() ? matcher.group().strip() : null;
    }

    private static String phone(String text) {
        Matcher matcher = PHONE.matcher(text);
        while (matcher.find()) {
            long digits = matcher.group().chars().filter(Character::isDigit).count();
            if (digits >= 10 && digits <= 13) {
                return matcher.group().strip();
            }
        }
        return null;
    }

    private static List<Link> links(String text) {
        Set<Link> links = new LinkedHashSet<>();
        Matcher matcher = URL.matcher(text);
        while (matcher.find()) {
            String url = matcher.group().strip();
            links.add(new Link(label(url), withScheme(url)));
        }
        return List.copyOf(links);
    }

    private static String label(String url) {
        String lower = url.toLowerCase();
        if (lower.contains("github")) {
            return "GitHub";
        }
        if (lower.contains("linkedin")) {
            return "LinkedIn";
        }
        if (lower.contains("leetcode")) {
            return "LeetCode";
        }
        return "Portfolio";
    }

    private static String withScheme(String url) {
        return url.matches("(?i)^https?://.*") ? url : "https://" + url;
    }

    private String location(String raw) {
        for (String line : raw.split("\\R")) {
            if (!locations.mentionsCity(line)) {
                continue;
            }
            List<String> parts = new ArrayList<>();
            for (String part : line.split("\\|")) {
                String cleaned = URL.matcher(EMAIL.matcher(part).replaceAll(" ")).replaceAll(" ");
                cleaned = PHONE.matcher(cleaned).replaceAll(" ");
                cleaned = WHITESPACE.matcher(cleaned).replaceAll(" ").strip();
                if (!cleaned.isBlank() && !cleaned.chars().allMatch(c -> !Character.isLetterOrDigit(c))) {
                    parts.add(cleaned);
                }
            }
            if (!parts.isEmpty()) {
                return String.join(", ", parts);
            }
        }
        return null;
    }
}
