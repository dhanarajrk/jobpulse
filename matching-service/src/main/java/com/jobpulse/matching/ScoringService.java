package com.jobpulse.matching;

import com.jobpulse.common.skills.SkillEntry;
import com.jobpulse.common.skills.SkillMatcher;
import com.jobpulse.common.skills.SkillNormalizer;
import com.jobpulse.common.dto.JobDto;
import com.jobpulse.common.dto.ProfileDto;
import com.jobpulse.common.dto.SkillDto;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Deterministic 0-100 scorer (spec section 10); every input, including now, comes from the caller. */
@Component
public class ScoringService implements Scorer {

    private static final int MAX_AGE_DAYS = 7;
    private static final double TITLE_FULL_AT = 0.8;
    private static final double GENERIC_MIN_OVERLAP = 0.40;

    private final SkillMatcher skillMatcher;
    private final SkillNormalizer skillNormalizer;
    private final GenericTitles genericTitles;
    private final TitleMatcher titleMatcher = new TitleMatcher();
    private final ExperienceHintParser experienceParser = new ExperienceHintParser();

    public ScoringService(SkillMatcher skillMatcher, SkillNormalizer skillNormalizer, GenericTitles genericTitles) {
        this.skillMatcher = skillMatcher;
        this.skillNormalizer = skillNormalizer;
        this.genericTitles = genericTitles;
    }

    @Override
    public ScoredJob score(ProfileDto profile, JobDto job, Instant now) {
        Set<String> required = requiredSkills(profile, job);
        Map<String, Double> levels = candidateLevels(profile);
        List<String> matched = required.stream().filter(levels::containsKey).toList();
        List<String> missing = required.stream().filter(name -> !levels.containsKey(name)).toList();
        double weightedMatched = matched.stream().mapToDouble(levels::get).sum();
        double overlap = required.isEmpty() ? 0 : weightedMatched / required.size();

        double skillPoints = 50 * overlap;
        double titlePoints = titlePoints(profile, job, overlap);
        ExperienceRequirement requirement = experienceParser.parse(job.experienceHint(), job.description());
        double experiencePoints = experiencePoints(profile, requirement);
        double locationPoints = locationPoints(profile, job);
        double freshnessPoints = freshnessPoints(job, now);

        ScoreComponents components = new ScoreComponents(skillPoints, titlePoints, experiencePoints,
                locationPoints, freshnessPoints);
        boolean generic = genericTitles.matches(job.title()) && overlap >= GENERIC_MIN_OVERLAP;
        List<String> reasons = reasons(required, matched, overlap, titlePoints, generic, requirement,
                experiencePoints, locationPoints, freshnessPoints);
        return new ScoredJob(job, clamp(components.total(), 0, 100), new ScoreBreakdown(components, matched, missing),
                reasons);
    }

    private Set<String> requiredSkills(ProfileDto profile, JobDto job) {
        Set<String> required = new LinkedHashSet<>();
        for (SkillEntry entry : skillMatcher.find(job.title() + " " + job.description())) {
            required.add(entry.name());
        }
        for (String raw : job.skillsDetected()) {
            String key = keyFor(raw);
            if (key != null) {
                required.add(key);
            }
        }
        // Raw/free-text candidate skills the catalog cannot see (e.g. "CAN Bus" before it was
        // catalogued) still count when the job text mentions the exact phrase.
        String jobText = phraseText(job.title() + " " + job.description());
        for (SkillDto skill : profile.skills()) {
            String key = keyFor(skill.name());
            if (key != null && phraseIn(jobText, skill.name())) {
                required.add(key);
            }
        }
        return required;
    }

    private Map<String, Double> candidateLevels(ProfileDto profile) {
        Map<String, Double> levels = new HashMap<>();
        for (SkillDto skill : profile.skills()) {
            String name = keyFor(skill.name());
            if (name != null) {
                levels.merge(name, levelWeight(skill.level()), Math::max);
            }
        }
        return levels;
    }

    /** Canonical catalog name when known, otherwise the raw name lower-cased (any-track skills). */
    private String keyFor(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String canonical = skillNormalizer.normalize(raw);
        return canonical != null ? canonical : raw.strip().toLowerCase(Locale.ROOT);
    }

    private static String phraseText(String value) {
        if (value == null) {
            return " ";
        }
        String normalized = value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").strip();
        return normalized.isEmpty() ? " " : " " + normalized + " ";
    }

    private static boolean phraseIn(String paddedText, String phrase) {
        if (phrase == null) {
            return false;
        }
        String normalized = phrase.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").strip();
        return normalized.length() >= 3 && paddedText.contains(" " + normalized + " ");
    }

    private static double levelWeight(String level) {
        return switch (level == null ? "" : level.toLowerCase(Locale.ROOT)) {
            case "advanced" -> 1.0;
            case "intermediate" -> 0.7;
            case "beginner" -> 0.4;
            default -> 0.4;
        };
    }

    private double titlePoints(ProfileDto profile, JobDto job, double overlap) {
        double best = 0;
        for (String target : profile.targetTitles()) {
            best = Math.max(best, titleMatcher.ratio(job.title(), target));
        }
        if (genericTitles.matches(job.title()) && overlap >= GENERIC_MIN_OVERLAP) {
            return 10;
        }
        return clamp(10 * Math.min(1, best / TITLE_FULL_AT), 0, 10);
    }

    private static double experiencePoints(ProfileDto profile, ExperienceRequirement requirement) {
        int months = Math.max(0, profile.totalExperienceMonths());
        if (requirement.fresherOnly()) {
            if (profile.isFresher() || months < 12) {
                return 20;
            }
            return months >= 36 ? 10 : 15;
        }
        if (requirement.minYears() <= 0) {
            return 20;
        }
        double shortfall = requirement.minYears() - months / 12.0;
        return clamp(20 * (1 - shortfall / 2), 0, 20);
    }

    private static double locationPoints(ProfileDto profile, JobDto job) {
        Set<String> preferred = profile.preferredLocations().stream()
                .map(value -> value.toLowerCase(Locale.ROOT).strip())
                .collect(Collectors.toSet());
        boolean remoteOk = preferred.contains("remote");
        boolean sameCountry = profile.country() == null || job.country() == null
                || profile.country().equalsIgnoreCase(job.country());
        if (job.city() != null && preferred.contains(job.city().toLowerCase(Locale.ROOT).strip())) {
            return 10;
        }
        if (job.remote()) {
            return remoteOk && sameCountry ? 10 : 0;
        }
        if (same(profile.state(), job.state())) {
            return 8;
        }
        return sameCountry ? 5 : 0;
    }

    private static double freshnessPoints(JobDto job, Instant now) {
        if (job.postedAt() == null || now == null) {
            return 0;
        }
        long ageDays = Math.max(0, Duration.between(job.postedAt(), now).toDays());
        return clamp(10 * (1 - (double) ageDays / MAX_AGE_DAYS), 0, 10);
    }

    private static List<String> reasons(Set<String> required, List<String> matched, double overlap,
            double titlePoints, boolean generic, ExperienceRequirement requirement, double experiencePoints,
            double locationPoints, double freshnessPoints) {
        List<String> reasons = new ArrayList<>(3);
        reasons.add(required.isEmpty() ? "No required skills detected in the job"
                : "Matches " + matched.size() + " of " + required.size() + " required skills");
        if (generic) {
            reasons.add("Generic title with " + Math.round(overlap * 100) + "% skill overlap");
        } else if (titlePoints >= 10) {
            reasons.add("Title matches a target role");
        } else {
            reasons.add("Title is a partial match to target roles");
        }
        if (requirement.fresherOnly() && experiencePoints >= 20) {
            reasons.add("Fresher profile fits an entry-level role");
        } else if (requirement.minYears() > 0 && experiencePoints == 0) {
            reasons.add("JobDto requires " + requirement.minYears() + "+ years");
        } else if (experiencePoints >= 10) {
            reasons.add("Experience fits the job requirement");
        } else if (locationPoints >= 10) {
            reasons.add("Preferred city or accepted remote job");
        } else if (locationPoints >= 8) {
            reasons.add("JobDto in the candidate's state");
        } else if (freshnessPoints >= 9) {
            reasons.add("Recently posted job");
        } else {
            reasons.add("Location and freshness only partially fit");
        }
        return reasons;
    }

    private static boolean same(String left, String right) {
        return left != null && right != null && left.strip().equalsIgnoreCase(right.strip());
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
