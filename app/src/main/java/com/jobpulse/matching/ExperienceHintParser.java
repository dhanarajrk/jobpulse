package com.jobpulse.matching;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads experience requirements from a job hint or its description. */
public final class ExperienceHintParser {

    private static final Pattern FRESHER = Pattern.compile("(?i)\\b(fresher|entry[ -]?level|graduate|trainee)\\b");
    private static final Pattern RANGE = Pattern.compile(
            "(?i)\\b(\\d{1,2})\\s*(?:-|–|to)\\s*(\\d{1,2})\\s*\\+?\\s*(?:years?|yrs?)\\b");
    private static final Pattern PLUS = Pattern.compile("(?i)\\b(\\d{1,2})\\s*\\+\\s*(?:years?|yrs?)\\b");
    private static final Pattern YEARS = Pattern.compile("(?i)\\b(\\d{1,2})\\s*(?:years?|yrs?)\\b");

    public ExperienceRequirement parse(String hint, String description) {
        String text = blank(hint) + " " + blank(description);
        boolean fresherOnly = FRESHER.matcher(text).find();
        Matcher range = RANGE.matcher(text);
        if (range.find()) {
            return new ExperienceRequirement(fresherOnly, Integer.parseInt(range.group(1)));
        }
        Matcher plus = PLUS.matcher(text);
        if (plus.find()) {
            return new ExperienceRequirement(fresherOnly, Integer.parseInt(plus.group(1)));
        }
        Matcher years = YEARS.matcher(text);
        if (years.find()) {
            return new ExperienceRequirement(fresherOnly, Integer.parseInt(years.group(1)));
        }
        return new ExperienceRequirement(fresherOnly, 0);
    }

    private static String blank(String value) {
        return value == null ? "" : value;
    }
}
