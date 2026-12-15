package com.jobpulse.jobs;

import com.jobpulse.common.skills.SkillEntry;
import com.jobpulse.common.skills.SkillMatcher;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Turns a source-specific raw job into the normalized shape (spec 9.2). */
public class JobNormalizer {

    private final SkillMatcher skillMatcher;
    private final LocationResolver locationResolver;

    public JobNormalizer(SkillMatcher skillMatcher, LocationResolver locationResolver) {
        this.skillMatcher = skillMatcher;
        this.locationResolver = locationResolver;
    }

    public Job normalize(RawJob raw, String searchCountryCode) {
        String title = raw.title() == null ? "" : raw.title();
        String description = HtmlToText.toPlainText(raw.description());
        List<String> skills = skillMatcher.find(title + " " + description).stream()
                .map(SkillEntry::name)
                .toList();
        LocationResolver.Resolved place = locationResolver.resolve(raw.location(), searchCountryCode);

        return new Job(id(raw.source(), raw.sourceJobId()), raw.source(), title, raw.company(), raw.location(),
                place.country(), place.state(), place.city(), raw.remote() || JobSource.isRemote(raw.location()),
                raw.employmentType(), experienceHint(raw, title, description), description, raw.applyUrl(),
                raw.postedAt(), Instant.now(), skills);
    }

    // No source fills experienceHint, so derive the minimum years from the posting text:
    // "4-6 years of experience" -> 4, "0-4 years" -> 0 (freshers welcome), "5+ years" in
    // an experience context -> 5. The RelevanceFilter gate then drops jobs above the
    // candidate's experience (unless senior roles are included).
    private static final Pattern RANGE = Pattern.compile("(\\d+)\\s*(?:-|–|—|to)\\s*(\\d+)\\s*(?:years?|yrs?)\\b");
    private static final Pattern PLUS = Pattern.compile("(\\d+)\\s*\\+\\s*(?:years?|yrs?)\\b");
    private static final Pattern SINGLE = Pattern.compile(
            "(\\d+)\\s*(?:years?|yrs?)\\s+(?:of\\s+)?experience\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern MINIMUM = Pattern.compile(
            "(?:minimum|at least)\\s*(\\d+)\\s*(?:years?|yrs?)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern SENIOR_HIGH = Pattern.compile(
            "\\b(lead|principal|staff|architect|manager|director|head of)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern SENIOR = Pattern.compile(
            "\\b(senior|sr\\.?)\\b", Pattern.CASE_INSENSITIVE);

    static String experienceHint(String title, String description) {
        String hint = parseExperienceHint(title) != null ? parseExperienceHint(title)
                : parseExperienceHint(description);
        if (hint == null && title != null) {
            // No explicit years: a seniority word in the title still signals a senior role,
            // so the experience gate drops it for freshers instead of treating it as 0 years.
            if (SENIOR_HIGH.matcher(title).find()) {
                return "6";
            }
            if (SENIOR.matcher(title).find()) {
                return "4";
            }
        }
        return hint;
    }

    private static String experienceHint(RawJob raw, String title, String description) {
        String hint = raw.experienceHint();
        return hint != null && !hint.isBlank() ? hint : experienceHint(title, description);
    }

    private static String parseExperienceHint(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Matcher range = RANGE.matcher(text);
        while (range.find()) {
            if (nearExperience(text, range)) {
                return range.group(1);
            }
        }
        Matcher plus = PLUS.matcher(text);
        while (plus.find()) {
            if (nearExperience(text, plus)) {
                return plus.group(1);
            }
        }
        Matcher single = SINGLE.matcher(text);
        if (single.find()) {
            return single.group(1);
        }
        Matcher minimum = MINIMUM.matcher(text);
        while (minimum.find()) {
            if (nearExperience(text, minimum)) {
                return minimum.group(1);
            }
        }
        return null;
    }

    /** Range/plus phrasing only counts when "experience" is nearby (skips "20+ years of excellence"). */
    private static boolean nearExperience(String text, Matcher match) {
        int from = Math.max(0, match.start() - 30);
        int to = Math.min(text.length(), match.end() + 60);
        return text.substring(from, to).toLowerCase(Locale.ROOT).contains("experience");
    }

    static String id(String source, String sourceJobId) {
        String value = (source == null ? "" : source) + (sourceJobId == null ? "" : sourceJobId);
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
