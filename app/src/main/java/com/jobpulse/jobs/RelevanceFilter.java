package com.jobpulse.jobs;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Keeps jobs matching the candidate's skills, with an experience gate (spec 9.9). */
public final class RelevanceFilter {

    private static final Pattern YEARS = Pattern.compile("(\\d+)");
    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+");

    public boolean keep(Job job, SearchRequest request) {
        int minYears = minRequiredYears(job.experienceHint());
        if (minYears > 0 && !request.includeSeniorRoles()
                && minYears > request.totalExperienceMonths() / 12 + 1) {
            return false;
        }
        Set<String> required = request.requiredSkills().stream()
                .map(value -> value.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        long matched = job.skillsDetected().stream()
                .map(value -> value.toLowerCase(Locale.ROOT))
                .filter(required::contains)
                .distinct()
                .count();
        if (matched >= 2) {
            return true;
        }
        return matched >= 1 && titleMatches(job.title(), request.targetTitles());
    }

    private static int minRequiredYears(String hint) {
        if (hint == null || hint.isBlank()) {
            return 0;
        }
        Matcher matcher = YEARS.matcher(hint);
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : 0;
    }

    private static boolean titleMatches(String title, java.util.List<String> targetTitles) {
        Set<String> jobTokens = tokens(title);
        for (String target : targetTitles) {
            if (target.equalsIgnoreCase(title)) {
                return true;
            }
            Set<String> targetTokens = tokens(target);
            if (targetTokens.isEmpty() || jobTokens.isEmpty()) {
                continue;
            }
            Set<String> common = targetTokens.stream().filter(jobTokens::contains).collect(Collectors.toSet());
            double similarity = (double) common.size() / (targetTokens.size() + jobTokens.size() - common.size());
            if (similarity >= 0.8) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> tokens(String value) {
        if (value == null) {
            return Set.of();
        }
        return NON_ALNUM.splitAsStream(value.toLowerCase(Locale.ROOT))
                .filter(token -> !token.isEmpty())
                .collect(Collectors.toSet());
    }
}
