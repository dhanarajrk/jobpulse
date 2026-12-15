package com.jobpulse.matching;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Token-set similarity of two titles, implemented in-house without a library. */
public final class TitleMatcher {

    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+");

    /** 1.0 for identical token sets, 0.0 when no token overlaps. */
    public double ratio(String left, String right) {
        Set<String> a = tokens(left);
        Set<String> b = tokens(right);
        if (a.isEmpty() || b.isEmpty()) {
            return 0;
        }
        long common = a.stream().filter(b::contains).count();
        return (double) common / (a.size() + b.size() - common);
    }

    private static Set<String> tokens(String value) {
        if (value == null) {
            return Set.of();
        }
        // Keep in sync with RelevanceFilter.tokens (job-aggregator-service): synonym canonical
        // tokens so "AI Engineer" vs "Machine Learning Engineer" (or front-end/frontend) overlap.
        Set<String> found = NON_ALNUM.splitAsStream(value.toLowerCase(Locale.ROOT))
                .filter(token -> !token.isEmpty())
                .collect(Collectors.toSet());
        if (found.contains("ai") || found.contains("ml")
                || (found.contains("machine") && found.contains("learning"))) {
            found.add("aiml");
        }
        if (found.contains("frontend") || (found.contains("front") && found.contains("end"))) {
            found.add("frontend");
        }
        if (found.contains("backend") || (found.contains("back") && found.contains("end"))) {
            found.add("backend");
        }
        if (found.contains("qa") || found.contains("tester") || found.contains("testing")
                || found.contains("sdet")) {
            found.add("testing");
        }
        if (found.contains("devops")) {
            found.add("sre");
        }
        if (found.contains("sre")) {
            found.add("devops");
        }
        if (found.contains("embedded")) {
            found.add("firmware");
        }
        if (found.contains("firmware")) {
            found.add("embedded");
        }
        if (found.contains("electrical")) {
            found.add("electronics");
        }
        if (found.contains("electronics") || found.contains("electronic")) {
            found.add("electrical");
            found.add("electronics");
        }
        if (found.contains("support")) {
            found.add("helpdesk");
        }
        if (found.contains("helpdesk") || (found.contains("help") && found.contains("desk"))) {
            found.add("support");
            found.add("helpdesk");
        }
        return found;
    }
}
