package com.jobpulse.common.skills;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Finds dictionary skills in free text with word boundaries, so "Java" does not match
 * "JavaScript" and "C++", ".NET" and "Node.js" are handled. Shared by parsing and scoring.
 */
@Component
public class SkillMatcher {

    private final List<EntryPatterns> entries;

    public SkillMatcher(SkillCatalog catalog) {
        List<EntryPatterns> compiled = new ArrayList<>();
        for (SkillEntry entry : catalog.entries()) {
            Set<String> aliases = new LinkedHashSet<>();
            aliases.add(entry.name());
            aliases.addAll(entry.aliases());
            List<Pattern> patterns = aliases.stream().map(SkillMatcher::wordPattern).toList();
            compiled.add(new EntryPatterns(entry, patterns));
        }
        this.entries = List.copyOf(compiled);
    }

    /** Skills found in the text, one per skill, in dictionary order. */
    public List<SkillEntry> find(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        List<SkillEntry> found = new ArrayList<>();
        for (EntryPatterns entry : entries) {
            for (Pattern pattern : entry.patterns()) {
                if (pattern.matcher(text).find()) {
                    found.add(entry.entry());
                    break;
                }
            }
        }
        return found;
    }

    private static Pattern wordPattern(String alias) {
        String quoted = Pattern.quote(alias);
        boolean startsWithWord = Character.isLetterOrDigit(alias.charAt(0));
        boolean endsWithWord = Character.isLetterOrDigit(alias.charAt(alias.length() - 1));
        String regex = "(?i)"
                + (startsWithWord ? "(?<![A-Za-z0-9])" : "")
                + quoted
                + (endsWithWord ? "(?![A-Za-z0-9])" : "");
        return Pattern.compile(regex);
    }

    private record EntryPatterns(SkillEntry entry, List<Pattern> patterns) {
    }
}
