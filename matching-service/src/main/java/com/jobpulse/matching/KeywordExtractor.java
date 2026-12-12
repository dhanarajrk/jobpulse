package com.jobpulse.matching;

import com.jobpulse.common.dto.JobDto;
import com.jobpulse.common.skills.SkillEntry;
import com.jobpulse.common.skills.SkillMatcher;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Extracts at most 25 job keywords: dictionary skills, the exact title, then repeated significant terms (spec 14.4). */
@Component
public class KeywordExtractor {

    private static final int MAX = 25;
    private static final Pattern TOKEN = Pattern.compile("[a-z][a-z0-9+#.]{1,}");
    private static final Set<String> STOPWORDS = Set.of(
            "the", "a", "an", "and", "or", "to", "of", "in", "for", "with", "on", "at", "by", "is", "are", "be",
            "you", "we", "our", "your", "will", "have", "has", "as", "it", "this", "that", "from", "into", "all",
            "team", "role", "job", "work", "experience", "years", "year", "required", "looking", "join", "across");

    private final SkillMatcher skillMatcher;

    public KeywordExtractor(SkillMatcher skillMatcher) {
        this.skillMatcher = skillMatcher;
    }

    public List<String> extract(JobDto job) {
        if (job == null) {
            return List.of();
        }
        String text = (job.title() == null ? "" : job.title()) + "\n"
                + (job.description() == null ? "" : job.description());
        Set<String> ordered = new LinkedHashSet<>();
        Set<String> seen = new LinkedHashSet<>();
        for (SkillEntry entry : skillMatcher.find(text)) {
            add(ordered, seen, entry.name());
        }
        if (job.title() != null && !job.title().isBlank()) {
            add(ordered, seen, job.title().strip());
        }
        // Repeated significant terms, most frequent first, then alphabetical.
        Map<String, Integer> counts = new HashMap<>();
        Matcher matcher = TOKEN.matcher(text.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            String token = matcher.group().replaceAll("\\.+$", "");
            if (token.length() >= 2 && !STOPWORDS.contains(token)) {
                counts.merge(token, 1, Integer::sum);
            }
        }
        counts.entrySet().stream()
                .filter(e -> e.getValue() >= 2)
                .sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder())
                        .thenComparing(Map.Entry::getKey))
                .limit(MAX)
                .forEach(e -> add(ordered, seen, e.getKey()));
        List<String> result = new ArrayList<>(ordered);
        return result.size() <= MAX ? List.copyOf(result) : List.copyOf(result.subList(0, MAX));
    }

    private static void add(Set<String> ordered, Set<String> seen, String value) {
        if (value != null && !value.isBlank() && seen.add(value.strip().toLowerCase(Locale.ROOT))) {
            ordered.add(value.strip());
        }
    }
}
