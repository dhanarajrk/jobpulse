package com.jobpulse.matching;

import com.jobpulse.common.dto.TailorProfileDto;
import com.jobpulse.common.dto.TailorResponseDto;
import com.jobpulse.common.skills.SkillCatalog;
import com.jobpulse.common.skills.SkillEntry;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Deterministic keyword coverage (spec 14.4): covered in the draft, addable when the profile has evidence, else a real gap. */
@Component
public class KeywordMatcher {

    public record Result(int atsMatchPercent, List<String> covered, List<String> addable, List<String> notInProfile) {
        public Result {
            covered = covered == null ? List.of() : List.copyOf(covered);
            addable = addable == null ? List.of() : List.copyOf(addable);
            notInProfile = notInProfile == null ? List.of() : List.copyOf(notInProfile);
        }

        public TailorResponseDto.Keywords toKeywords() {
            return new TailorResponseDto.Keywords(covered, addable, notInProfile);
        }
    }

    private final SkillCatalog catalog;

    public KeywordMatcher(SkillCatalog catalog) {
        this.catalog = catalog;
    }

    public Result match(String draftText, List<String> keywords, TailorProfileDto profile) {
        String draft = draftText == null ? "" : draftText;
        String evidence = profileText(profile);
        List<String> covered = new ArrayList<>();
        List<String> addable = new ArrayList<>();
        List<String> notInProfile = new ArrayList<>();
        if (keywords != null) {
            for (String keyword : keywords) {
                if (keyword == null || keyword.isBlank()) {
                    continue;
                }
                if (contains(draft, keyword)) {
                    covered.add(keyword);
                } else if (contains(evidence, keyword)) {
                    addable.add(keyword);
                } else {
                    notInProfile.add(keyword);
                }
            }
        }
        int total = covered.size() + addable.size() + notInProfile.size();
        int percent = total == 0 ? 100 : (int) Math.round(100.0 * covered.size() / total);
        return new Result(percent, covered, addable, notInProfile);
    }

    /** Same-denominator "before" percent: JD keywords already present in the original profile text. */
    public int beforePercent(List<String> keywords, TailorProfileDto profile) {
        return match(profileText(profile), keywords, profile).atsMatchPercent();
    }

    public int count(String text, String keyword) {
        if (text == null || keyword == null || keyword.isBlank()) {
            return 0;
        }
        int count = 0;
        for (Pattern pattern : patternsFor(keyword)) {
            var matcher = pattern.matcher(text);
            while (matcher.find()) {
                count++;
            }
        }
        return count;
    }

    public boolean contains(String text, String keyword) {
        return count(text, keyword) > 0;
    }

    /** Patterns for the keyword plus its dictionary aliases (e.g. a skill name and its spellings). */
    List<Pattern> patternsFor(String keyword) {
        Set<String> forms = new LinkedHashSet<>();
        forms.add(keyword);
        catalog.find(keyword).ifPresent(entry -> {
            forms.add(entry.name());
            forms.addAll(entry.aliases());
        });
        // Also match when the keyword itself is an alias of some entry only via the catalog lookup above.
        List<Pattern> patterns = new ArrayList<>();
        for (String form : forms) {
            if (form != null && !form.isBlank()) {
                patterns.add(wordPattern(form.strip()));
            }
        }
        return patterns;
    }

    /** True when this catalog entry (by canonical name) is the keyword's skill. */
    boolean isSkill(String keyword, SkillEntry entry) {
        return catalog.find(keyword).map(found -> found.name().equals(entry.name())).orElse(false);
    }

    static String wordPatternRegex(String alias) {
        boolean startsWithWord = Character.isLetterOrDigit(alias.charAt(0));
        boolean endsWithWord = Character.isLetterOrDigit(alias.charAt(alias.length() - 1));
        return "(?i)" + (startsWithWord ? "(?<![A-Za-z0-9])" : "") + Pattern.quote(alias)
                + (endsWithWord ? "(?![A-Za-z0-9])" : "");
    }

    private static Pattern wordPattern(String alias) {
        return Pattern.compile(wordPatternRegex(alias));
    }

    /** All text that counts as profile evidence for addable keywords. */
    public static String profileText(TailorProfileDto profile) {
        if (profile == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        append(sb, profile.headline());
        profile.targetTitles().forEach(t -> append(sb, t));
        profile.skills().forEach(s -> {
            append(sb, s.name());
            append(sb, s.evidence());
        });
        profile.projects().forEach(p -> {
            append(sb, p.name());
            append(sb, p.summary());
            p.techStack().forEach(t -> append(sb, t));
            p.bullets().forEach(b -> append(sb, b));
        });
        profile.workHistory().forEach(w -> {
            append(sb, w.title());
            w.bullets().forEach(b -> append(sb, b));
        });
        profile.education().forEach(e -> {
            append(sb, e.degree());
            append(sb, e.institution());
        });
        return sb.toString();
    }

    /** Flattened tailored-resume text used for coverage and the 3-times keyword cap. */
    public static String resumeText(TailorResponseDto.Resume resume) {
        if (resume == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        append(sb, resume.headline());
        append(sb, resume.summary());
        resume.skills().forEach(g -> g.items().forEach(i -> append(sb, i)));
        resume.experience().forEach(e -> {
            append(sb, e.title());
            e.bullets().forEach(b -> append(sb, b));
        });
        resume.projects().forEach(p -> {
            append(sb, p.name());
            p.techStack().forEach(t -> append(sb, t));
            p.bullets().forEach(b -> append(sb, b));
        });
        resume.education().forEach(e -> {
            append(sb, e.degree());
            append(sb, e.institution());
        });
        return sb.toString();
    }

    private static void append(StringBuilder sb, String value) {
        if (value != null && !value.isBlank()) {
            sb.append(value).append('\n');
        }
    }
}
