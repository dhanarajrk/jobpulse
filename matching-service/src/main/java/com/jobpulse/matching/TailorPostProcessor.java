package com.jobpulse.matching;

import com.jobpulse.common.dto.JobDto;
import com.jobpulse.common.dto.ScoreBreakdownDto;
import com.jobpulse.common.dto.TailorProfileDto;
import com.jobpulse.common.dto.TailorResponseDto;
import com.jobpulse.common.skills.SkillCatalog;
import com.jobpulse.common.skills.SkillEntry;
import com.jobpulse.common.skills.SkillMatcher;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Plain-Java honesty and scoring enforcement (spec 14.7): the model never sets verdict, keyword percent,
 * titles, companies, dates, invented skills or invented numbers. Deterministic fallback (14.8) lives here too.
 */
@Component
public class TailorPostProcessor {

    private static final Pattern NUMBER = Pattern.compile("\\d+(?:\\.\\d+)?");
    static final String METRIC_PROMPT = "Add a number if true (users, % faster, team size).";

    private final SkillMatcher skillMatcher;
    private final SkillCatalog catalog;
    private final KeywordMatcher keywordMatcher;

    public TailorPostProcessor(SkillMatcher skillMatcher, SkillCatalog catalog, KeywordMatcher keywordMatcher) {
        this.skillMatcher = skillMatcher;
        this.catalog = catalog;
        this.keywordMatcher = keywordMatcher;
    }

    // ---------- agent path ----------

    public TailorResponseDto process(TailorDraftJson draft, TailorProfileDto profile, JobDto job,
            ScoreBreakdownDto breakdown, List<String> keywords) {
        TailorDraftJson.DraftResume resume = draft == null || draft.resume() == null
                ? new TailorDraftJson.DraftResume("", "", List.of(), List.of(), List.of(), List.of())
                : draft.resume();
        Set<String> tokenSet = skillTokens(profile, keywords);
        List<TailorResponseDto.Experience> experience = new ArrayList<>();
        for (int i = 0; i < profile.workHistory().size(); i++) {
            var original = profile.workHistory().get(i);
            List<String> bullets = i < resume.experience().size()
                    ? cleanBullets(resume.experience().get(i).bullets(),
                            allowedNumbers(original.bullets(), original.startDate(), original.endDate()))
                    : List.of();
            if (bullets.isEmpty()) {
                bullets = numericFirst(original.bullets());
            }
            bullets = stripKeywordPipeSuffixes(bullets, tokenSet);
            experience.add(new TailorResponseDto.Experience(original.title(), original.company(), original.startDate(),
                    original.endDate(), bullets));
        }
        List<TailorResponseDto.Project> projects = new ArrayList<>();
        for (int i = 0; i < profile.projects().size(); i++) {
            var original = profile.projects().get(i);
            List<String> bullets = i < resume.projects().size()
                    ? cleanBullets(resume.projects().get(i).bullets(),
                            allowedNumbers(original.bullets(), original.name()))
                    : List.of();
            if (bullets.isEmpty()) {
                bullets = numericFirst(original.bullets());
            }
            bullets = stripKeywordPipeSuffixes(bullets, tokenSet);
            projects.add(new TailorResponseDto.Project(original.name(), original.techStack(), bullets,
                    original.dates(), original.links()));
        }
        List<TailorResponseDto.Education> education = educationOf(profile);
        List<TailorResponseDto.SkillGroup> skills = cleanSkills(resume.skills(), profile, breakdown);
        String summary = resume.summary() == null || resume.summary().isBlank()
                ? fallbackSummary(profile) : resume.summary().strip();
        TailorResponseDto.Resume cleaned = new TailorResponseDto.Resume("", summary, skills, experience, projects,
                education);
        List<String> strengths = nonBlank(draft == null ? List.of() : draft.strengths(), 5);
        List<String> gaps = nonBlank(draft == null ? List.of() : draft.gaps(), 5);
        if (strengths.isEmpty()) {
            strengths = derivedStrengths(breakdown);
        }
        if (gaps.isEmpty()) {
            gaps = derivedGaps(breakdown);
        }
        Double rating = draft == null ? null : draft.rating();
        return finalizeResume(cleaned, profile, job, breakdown, keywords, strengths, gaps, rating, "agent");
    }

    // ---------- deterministic fallback (14.8) ----------

    public TailorResponseDto fallback(TailorProfileDto profile, JobDto job, ScoreBreakdownDto breakdown,
            List<String> keywords) {
        Set<String> tokenSet = skillTokens(profile, keywords);
        List<TailorResponseDto.Experience> experience = profile.workHistory().stream()
                .map(w -> new TailorResponseDto.Experience(w.title(), w.company(), w.startDate(), w.endDate(),
                        stripKeywordPipeSuffixes(numericFirst(w.bullets()), tokenSet)))
                .toList();
        List<TailorResponseDto.Project> projects = profile.projects().stream()
                .map(p -> new TailorResponseDto.Project(p.name(), p.techStack(),
                        stripKeywordPipeSuffixes(numericFirst(p.bullets()), tokenSet), p.dates(), p.links()))
                .toList();
        List<TailorResponseDto.Education> education = educationOf(profile);
        TailorResponseDto.Resume cleaned = new TailorResponseDto.Resume("", fallbackSummary(profile),
                fallbackSkills(profile, breakdown), experience, projects, education);
        return finalizeResume(cleaned, profile, job, breakdown, keywords, derivedStrengths(breakdown),
                derivedGaps(breakdown), null, "deterministic_fallback");
    }

    // ---------- shared finalize: headline, keyword cap, rating/verdict, metrics, coverage ----------

    private TailorResponseDto finalizeResume(TailorResponseDto.Resume resume, TailorProfileDto profile, JobDto job,
            ScoreBreakdownDto breakdown, List<String> keywords, List<String> strengths, List<String> gaps,
            Double modelRating, String mode) {
        List<String> flatSkills = resume.skills().stream().flatMap(g -> g.items().stream()).toList();
        String title = job == null || job.title() == null || job.title().isBlank() ? "" : job.title().strip();
        String headline = title + (flatSkills.isEmpty() ? ""
                : " | " + String.join(" · ", flatSkills.stream().limit(3).toList()));
        TailorResponseDto.Resume withHeadline = new TailorResponseDto.Resume(headline, resume.summary(),
                resume.skills(), resume.experience(), resume.projects(), resume.education());
        TailorResponseDto.Resume capped = capKeywords(withHeadline, keywords);
        double rating = clampedRating(modelRating, breakdown);
        KeywordMatcher.Result coverage = keywordMatcher.match(KeywordMatcher.resumeText(capped), keywords, profile);
        return new TailorResponseDto("", rating, verdictFor(rating), strengths, gaps, coverage.atsMatchPercent(),
                keywordMatcher.beforePercent(keywords, profile),
                coverage.toKeywords(), capped, metricSuggestions(capped), List.of(), mode, null);
    }

    static double deterministicRating(ScoreBreakdownDto breakdown) {
        double score = breakdown == null ? 0 : breakdown.score();
        return clamp(score / 10.0, 0, 10);
    }

    static double clampedRating(Double modelRating, ScoreBreakdownDto breakdown) {
        double deterministic = deterministicRating(breakdown);
        if (modelRating == null || modelRating.isNaN() || modelRating.isInfinite()) {
            return roundHalf(deterministic);
        }
        double limited = clamp(modelRating, deterministic - 1.5, deterministic + 1.5);
        return clamp(roundHalf(limited), 0, 10);
    }

    static double roundHalf(double value) {
        return Math.round(value * 2) / 2.0;
    }

    static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    static String verdictFor(double rating) {
        if (rating >= 7.0) {
            return "APPLY";
        }
        return rating >= 5.0 ? "APPLY_WITH_CHANGES" : "SKIP";
    }

    // ---------- bullets / numbers ----------

    static List<String> cleanBullets(List<String> draftBullets, Set<String> allowedNumbers) {
        List<String> cleaned = new ArrayList<>();
        if (draftBullets != null) {
            for (String bullet : draftBullets) {
                if (bullet == null || bullet.isBlank()) {
                    continue;
                }
                String trimmed = bullet.strip();
                if (!numbersIn(trimmed).stream().allMatch(allowedNumbers::contains)) {
                    continue; // invented number: drop the bullet (spec 14.7)
                }
                cleaned.add(trimmed);
            }
        }
        return numericFirst(cleaned).stream().limit(4).toList();
    }

    // Defensive cleanup: parsed bullets sometimes carry a trailing "| Skill, Skill" artifact segment
    // (PDF text line joins). Strip it only when every token in the segment is a known skill/keyword.
    static List<String> stripKeywordPipeSuffixes(List<String> bullets, Set<String> tokens) {
        if (bullets == null || tokens == null || tokens.isEmpty()) {
            return bullets == null ? List.of() : bullets;
        }
        return bullets.stream().map(b -> stripKeywordPipeSuffix(b, tokens)).toList();
    }

    static String stripKeywordPipeSuffix(String bullet, Set<String> tokens) {
        if (bullet == null) {
            return "";
        }
        int idx = bullet.lastIndexOf('|');
        if (idx < 0) {
            return bullet;
        }
        String tail = bullet.substring(idx + 1).strip();
        if (tail.isEmpty()) {
            return bullet.substring(0, idx).strip();
        }
        for (String segment : tail.split(",")) {
            String seg = segment.strip().toLowerCase(Locale.ROOT);
            if (seg.isEmpty()) {
                continue;
            }
            if (!tokens.contains(seg)
                    && !Arrays.stream(seg.split("\\s+")).allMatch(tokens::contains)) {
                return bullet;
            }
        }
        return bullet.substring(0, idx).strip();
    }

    private static Set<String> skillTokens(TailorProfileDto profile, List<String> keywords) {
        Set<String> tokens = new HashSet<>();
        profile.skills().forEach(s -> {
            if (s.name() != null) {
                tokens.add(s.name().strip().toLowerCase(Locale.ROOT));
            }
        });
        if (keywords != null) {
            keywords.forEach(k -> {
                if (k != null) {
                    tokens.add(k.strip().toLowerCase(Locale.ROOT));
                }
            });
        }
        return tokens;
    }

    private static List<TailorResponseDto.Education> educationOf(TailorProfileDto profile) {
        return profile.education().stream()
                .map(e -> new TailorResponseDto.Education(dedupeDegree(e.degree(), e.institution()),
                        e.institution(), e.startYear(), e.endYear()))
                .toList();
    }

    // Parsed degree strings sometimes repeat the full "degree | institution | years" line; cut at the
    // institution so the renderer does not print it twice.
    static String dedupeDegree(String degree, String institution) {
        if (degree == null || institution == null || institution.isBlank()) {
            return degree == null ? "" : degree;
        }
        int idx = degree.toLowerCase(Locale.ROOT).indexOf(institution.strip().toLowerCase(Locale.ROOT));
        if (idx < 0) {
            return degree;
        }
        if (idx == 0) {
            return degree.strip().equalsIgnoreCase(institution.strip()) ? "" : degree;
        }
        return degree.substring(0, idx).replaceAll("[,|/\\-\\s]+$", "").strip();
    }

    static List<String> numericFirst(List<String> bullets) {
        if (bullets == null) {
            return List.of();
        }
        List<String> nonBlank = bullets.stream().filter(b -> b != null && !b.isBlank()).map(String::strip).toList();
        List<String> numeric = nonBlank.stream().filter(b -> NUMBER.matcher(b).find()).toList();
        List<String> rest = nonBlank.stream().filter(b -> !NUMBER.matcher(b).find()).toList();
        List<String> merged = new ArrayList<>(numeric);
        merged.addAll(rest);
        return merged.stream().limit(4).toList();
    }

    static Set<String> numbersIn(String text) {
        Set<String> numbers = new HashSet<>();
        if (text != null) {
            Matcher matcher = NUMBER.matcher(text);
            while (matcher.find()) {
                numbers.add(normalizeNumber(matcher.group()));
            }
        }
        return numbers;
    }

    private static String normalizeNumber(String raw) {
        try {
            return new BigDecimal(raw).stripTrailingZeros().toPlainString();
        } catch (NumberFormatException e) {
            return raw;
        }
    }

    private static Set<String> allowedNumbers(List<String> originalBullets, String... extraTexts) {
        Set<String> allowed = new HashSet<>();
        if (originalBullets != null) {
            originalBullets.forEach(b -> allowed.addAll(numbersIn(b)));
        }
        for (String extra : extraTexts) {
            allowed.addAll(numbersIn(extra));
        }
        return allowed;
    }

    // ---------- skills ----------

    private List<TailorResponseDto.SkillGroup> cleanSkills(List<TailorDraftJson.DraftSkillGroup> draftGroups,
            TailorProfileDto profile, ScoreBreakdownDto breakdown) {
        Map<String, String> allowed = allowedSkills(profile);
        List<TailorResponseDto.SkillGroup> cleaned = new ArrayList<>();
        Set<String> used = new HashSet<>();
        if (draftGroups != null) {
            for (var group : draftGroups) {
                List<String> items = new ArrayList<>();
                for (String item : group.items()) {
                    if (item == null || item.isBlank()) {
                        continue;
                    }
                    String canonical = allowed.get(item.strip().toLowerCase(Locale.ROOT));
                    if (canonical == null) {
                        continue;
                    }
                    if (used.add(canonical.toLowerCase(Locale.ROOT))) {
                        items.add(canonical);
                    }
                }
                if (!items.isEmpty()) {
                    cleaned.add(new TailorResponseDto.SkillGroup(group.group(), items));
                }
            }
        }
        return cleaned.isEmpty() ? fallbackSkills(profile, breakdown) : cleaned;
    }

    private Map<String, String> allowedSkills(TailorProfileDto profile) {
        Map<String, String> allowed = new HashMap<>();
        profile.skills().forEach(s -> allowed.put(s.name().strip().toLowerCase(Locale.ROOT), s.name().strip()));
        for (SkillEntry entry : skillMatcher.find(KeywordMatcher.profileText(profile))) {
            allowed.putIfAbsent(entry.name().strip().toLowerCase(Locale.ROOT), entry.name().strip());
        }
        // Alias keys for allowed canonical skills so model spellings canonicalize instead of dropping.
        for (SkillEntry entry : catalog.entries()) {
            String canonical = allowed.get(entry.name().strip().toLowerCase(Locale.ROOT));
            if (canonical != null) {
                for (String alias : entry.aliases()) {
                    allowed.putIfAbsent(alias.strip().toLowerCase(Locale.ROOT), canonical);
                }
            }
        }
        return allowed;
    }

    static List<TailorResponseDto.SkillGroup> fallbackSkills(TailorProfileDto profile, ScoreBreakdownDto breakdown) {
        Set<String> matched = new HashSet<>();
        if (breakdown != null) {
            breakdown.matched().forEach(s -> matched.add(s.strip().toLowerCase(Locale.ROOT)));
        }
        List<com.jobpulse.common.dto.SkillDto> ordered = new ArrayList<>(profile.skills());
        ordered.sort(Comparator
                .comparing((com.jobpulse.common.dto.SkillDto s) -> !matched.contains(s.name().strip().toLowerCase(Locale.ROOT)))
                .thenComparing(s -> s.name().strip().toLowerCase(Locale.ROOT)));
        Map<String, List<String>> byGroup = new LinkedHashMap<>();
        for (var skill : ordered) {
            String group = skill.category() == null || skill.category().isBlank() ? "Skills"
                    : Character.toUpperCase(skill.category().charAt(0)) + skill.category().substring(1);
            byGroup.computeIfAbsent(group, k -> new ArrayList<>()).add(skill.name());
        }
        return byGroup.entrySet().stream()
                .map(e -> new TailorResponseDto.SkillGroup(e.getKey(), e.getValue()))
                .toList();
    }

    // ---------- keyword cap (at most 3 occurrences each) ----------

    private TailorResponseDto.Resume capKeywords(TailorResponseDto.Resume resume, List<String> keywords) {
        if (keywords == null || keywords.isEmpty()) {
            return resume;
        }
        // Cap counts skills + bullets only: the headline is built by code from the posting title (14.7)
        // and the summary is templated, so counting them would delete words from original bullets.
        Map<String, Integer> used = new HashMap<>();
        String headline = resume.headline();
        String summary = resume.summary();
        List<TailorResponseDto.SkillGroup> skills = new ArrayList<>();
        for (var group : resume.skills()) {
            List<String> items = group.items().stream().map(i -> capText(i, keywords, used))
                    .filter(i -> !i.isBlank()).toList();
            if (!items.isEmpty()) {
                skills.add(new TailorResponseDto.SkillGroup(group.group(), items));
            }
        }
        // Identity fields (titles, companies, dates, names) are never capped: spec 14.7 overwrites them from the profile.
        List<TailorResponseDto.Experience> experience = resume.experience().stream()
                .map(e -> new TailorResponseDto.Experience(e.title(), e.company(), e.start(), e.end(),
                        e.bullets().stream().map(b -> capText(b, keywords, used)).filter(b -> !b.isBlank()).toList()))
                .toList();
        List<TailorResponseDto.Project> projects = resume.projects().stream()
                .map(p -> new TailorResponseDto.Project(p.name(), p.techStack(),
                        p.bullets().stream().map(b -> capText(b, keywords, used)).filter(b -> !b.isBlank()).toList(),
                        p.dates(), p.links()))
                .toList();
        List<TailorResponseDto.Education> education = resume.education();
        return new TailorResponseDto.Resume(headline, summary, skills, experience, projects, education);
    }

    private String capText(String text, List<String> keywords, Map<String, Integer> used) {
        if (text == null || text.isBlank()) {
            return text == null ? "" : text;
        }
        String result = text;
        for (String keyword : keywords) {
            String key = keyword.strip().toLowerCase(Locale.ROOT);
            Set<String> seenPatterns = new HashSet<>();
            for (Pattern pattern : keywordMatcher.patternsFor(keyword)) {
                // Dedupe alias patterns that are case variants of the same regex.
                String signature = pattern.pattern().toLowerCase(Locale.ROOT);
                if (!seenPatterns.add(signature)) {
                    continue;
                }
                Matcher matcher = pattern.matcher(result);
                StringBuffer sb = new StringBuffer();
                while (matcher.find()) {
                    int count = used.merge(key, 1, Integer::sum);
                    matcher.appendReplacement(sb, count <= 3 ? Matcher.quoteReplacement(matcher.group()) : "");
                }
                matcher.appendTail(sb);
                result = sb.toString().replaceAll("\\s{2,}", " ").strip();
            }
        }
        return result;
    }

    // ---------- metrics / summaries / strengths ----------

    static List<TailorResponseDto.MetricSuggestion> metricSuggestions(TailorResponseDto.Resume resume) {
        List<TailorResponseDto.MetricSuggestion> suggestions = new ArrayList<>();
        for (var entry : resume.experience()) {
            for (String bullet : entry.bullets()) {
                if (!NUMBER.matcher(bullet).find()) {
                    suggestions.add(new TailorResponseDto.MetricSuggestion("experience",
                            safe(entry.company()), bullet, METRIC_PROMPT));
                }
            }
        }
        for (var entry : resume.projects()) {
            for (String bullet : entry.bullets()) {
                if (!NUMBER.matcher(bullet).find()) {
                    suggestions.add(new TailorResponseDto.MetricSuggestion("projects",
                            safe(entry.name()), bullet, METRIC_PROMPT));
                }
            }
        }
        return suggestions;
    }

    static String fallbackSummary(TailorProfileDto profile) {
        List<String> top = profile.skills().stream().map(s -> s.name()).filter(n -> n != null && !n.isBlank())
                .limit(3).toList();
        String skills = String.join(", ", top);
        if (profile.isFresher()) {
            return skills.isBlank() ? "Fresher with hands-on project experience."
                    : "Fresher with hands-on experience in " + skills;
        }
        return skills.isBlank() ? "Experienced professional with hands-on project experience."
                : "Professional with hands-on experience in " + skills;
    }

    static List<String> derivedStrengths(ScoreBreakdownDto breakdown) {
        if (breakdown == null || breakdown.matched().isEmpty()) {
            return List.of();
        }
        return List.of("Matched skills: " + String.join(", ", breakdown.matched()));
    }

    static List<String> derivedGaps(ScoreBreakdownDto breakdown) {
        if (breakdown == null || breakdown.missing().isEmpty()) {
            return List.of();
        }
        return List.of("Missing skills: " + String.join(", ", breakdown.missing()));
    }

    private static List<String> nonBlank(List<String> values, int limit) {
        if (values == null) {
            return List.of();
        }
        return values.stream().filter(v -> v != null && !v.isBlank()).map(String::strip).limit(limit).toList();
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
