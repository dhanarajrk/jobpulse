package com.jobpulse.jobs;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Collapses the same company/title/location seen on more than one source (spec 9.6). */
public final class Dedupe {

    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+");

    public static List<Job> apply(List<Job> jobs) {
        Map<String, Job> byKey = new LinkedHashMap<>();
        for (Job job : jobs) {
            String key = key(job);
            Job current = byKey.get(key);
            if (current == null || prefer(job, current)) {
                byKey.put(key, job);
            }
        }
        return List.copyOf(byKey.values());
    }

    static String key(Job job) {
        return (job.company() == null ? "" : job.company().toLowerCase(java.util.Locale.ROOT))
                + "|" + normalize(job.title()) + "|" + normalize(job.location());
    }

    static boolean prefer(Job candidate, Job current) {
        if (candidate.postedAt() == null) {
            return false;
        }
        if (current.postedAt() == null) {
            return true;
        }
        if (!candidate.postedAt().equals(current.postedAt())) {
            return candidate.postedAt().isAfter(current.postedAt());
        }
        return candidate.applyUrl() != null && current.applyUrl() == null;
    }

    private static String normalize(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder normalized = new StringBuilder();
        for (String token : NON_ALNUM.split(value.toLowerCase(java.util.Locale.ROOT))) {
            if (!token.isEmpty() && !token.equals("remote")) {
                if (normalized.length() > 0) {
                    normalized.append(' ');
                }
                normalized.append(token);
            }
        }
        return normalized.toString();
    }
}
