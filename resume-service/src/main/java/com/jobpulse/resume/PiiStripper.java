package com.jobpulse.resume;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Removes the personal data that must never reach a model: emails, phone numbers,
 * profile links and street-level address parts. City, state and country stay because
 * job location depends on them.
 */
@Component
public class PiiStripper {

    private static final Pattern EMAIL = Pattern.compile("(?i)\\b[\\w.+-]+@[\\w-]+(?:\\.[\\w-]+)+\\b");
    private static final Pattern URL = Pattern.compile(
            "(?i)\\b(?:https?://|www\\.)\\S+|\\b(?:[\\w-]+\\.)+(?:com|in|io|org|net|dev|me|co|ai)/\\S*");
    private static final Pattern PHONE = Pattern.compile("(?<![\\w+])\\+?\\d(?:[ \\t().-]*\\d){8,}(?![\\w])");
    private static final Pattern STREET_WORD = Pattern.compile(
            "(?i)\\b(?:street|road|lane|nagar|colony|layout|enclave|apartments?|society|residency|towers?|buildings?|bldg)\\b");
    private static final Pattern NUMBERED_STREET = Pattern.compile(
            "(?i)\\b\\d+(?:st|nd|rd|th)?[ \\t]+(?:cross|main|stage|block|sector)\\b"
                    + "|\\b(?:flat|plot|house|door|apt|apartment|block|sector)[ \\t]*(?:no\\.?|number|#)?[ \\t]*[-:]?[ \\t]*[\\w/-]*\\d[\\w/-]*");
    private static final Pattern BARE_NUMBER = Pattern.compile("\\d{1,4}[A-Za-z]?");
    private static final Pattern PINCODE = Pattern.compile("\\b\\d{6}\\b");
    private static final Pattern PIN_LABEL = Pattern.compile("(?i)\\bpin(?:code)?\\b[ \\t]*[:#-]?[ \\t]*\\d{6}");
    private static final Pattern INDIAN_STATE = Pattern.compile(
            "(?i)\\b(?:Andhra Pradesh|Arunachal Pradesh|Assam|Bihar|Chhattisgarh|Goa|Gujarat|Haryana|"
                    + "Himachal Pradesh|Jharkhand|Karnataka|Kerala|Madhya Pradesh|Maharashtra|Manipur|"
                    + "Meghalaya|Mizoram|Nagaland|Odisha|Punjab|Rajasthan|Sikkim|Tamil Nadu|Telangana|"
                    + "Tripura|Uttar Pradesh|Uttarakhand|West Bengal|Delhi|Chandigarh|Puducherry|Ladakh|"
                    + "Lakshadweep|Jammu and Kashmir|Andaman and Nicobar Islands|"
                    + "Dadra and Nagar Haveli and Daman and Diu)\\b");

    public String strip(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String cleaned = PIN_LABEL.matcher(text).replaceAll(" ");
        cleaned = EMAIL.matcher(cleaned).replaceAll(" ");
        cleaned = URL.matcher(cleaned).replaceAll(" ");
        cleaned = removePhones(cleaned);
        cleaned = cleanLines(cleaned);
        return cleaned.replaceAll("[ \\t]{2,}", " ").strip();
    }

    private String removePhones(String text) {
        Matcher matcher = PHONE.matcher(text);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            long digits = matcher.group().chars().filter(Character::isDigit).count();
            boolean looksLikePhone = digits >= 10 && digits <= 13;
            matcher.appendReplacement(out, looksLikePhone ? " " : Matcher.quoteReplacement(matcher.group()));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private String cleanLines(String text) {
        List<String> kept = new ArrayList<>();
        for (String line : text.split("\\R")) {
            List<String> segments = new ArrayList<>();
            for (String raw : line.split(",")) {
                String segment = raw.strip();
                if (segment.isEmpty() || isStreetSegment(segment)) {
                    continue;
                }
                segments.add(removePincode(segment, line));
            }
            if (!segments.isEmpty()) {
                kept.add(String.join(", ", segments).strip());
            }
        }
        return String.join("\n", kept);
    }

    private boolean isStreetSegment(String segment) {
        if (BARE_NUMBER.matcher(segment).matches()) {
            return true;
        }
        return STREET_WORD.matcher(segment).find() || NUMBERED_STREET.matcher(segment).find();
    }

    private String removePincode(String segment, String line) {
        if (!INDIAN_STATE.matcher(line).find()) {
            return segment;
        }
        return PINCODE.matcher(segment).replaceAll("").strip();
    }
}
