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
        return NON_ALNUM.splitAsStream(value.toLowerCase(Locale.ROOT))
                .filter(token -> !token.isEmpty())
                .collect(Collectors.toSet());
    }
}
