package com.jobpulse.jobs;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Keeps jobs matching the candidate's skills, with a local experience/seniority gate (spec 9.9). */
public final class RelevanceFilter {

    private static final Pattern YEARS = Pattern.compile("(\\d+)");
    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+");

    // Seniority words the upstream hint can miss (e.g. a raw hint of 1 on a "Staff ..." title).
    private static final Set<String> SENIOR_WORDS =
            Set.of("senior", "lead", "staff", "principal", "architect", "manager", "director");
    // Catalog soft skills appear in almost every job description; alone they must not keep a job.
    private static final Set<String> SOFT_SKILLS = Set.of("communication", "teamwork", "leadership",
            "problem solving", "time management", "adaptability", "critical thinking", "collaboration",
            "presentation", "mentoring");
    // Role filler that must not count as a title match ("Frontend Developer" vs "Full Stack Developer").
    private static final Set<String> GENERIC_TITLE_WORDS = Set.of("developer", "engineer", "software",
            "programmer", "dev", "sde", "intern", "junior", "senior", "associate", "lead", "entry",
            "level", "fresher", "graduate", "trainee");

    public boolean keep(Job job, SearchRequest request) {
        int minYears = minRequiredYears(job.experienceHint());
        int tolerance = request.totalExperienceMonths() == 0 ? 0 : 1;
        if (minYears > 0 && !request.includeSeniorRoles()
                && minYears > request.totalExperienceMonths() / 12 + tolerance) {
            return false;
        }
        // Fresher/junior candidates never see senior-titled roles locally, whatever the hint says.
        if (!request.includeSeniorRoles() && request.totalExperienceMonths() < 36
                && isSeniorTitle(job.title())) {
            return false;
        }
        Set<String> required = request.requiredSkills().stream()
                .map(value -> value.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        // Soft skills alone never keep a job; they only count when they are all the candidate has.
        Set<String> technical = required.stream().filter(skill -> !SOFT_SKILLS.contains(skill))
                .collect(Collectors.toSet());
        Set<String> pool = technical.isEmpty() ? required : technical;
        // Catalog-detected skills plus any candidate skill named in the posting text: skills
        // outside the catalog ("CAN Bus") still match when the job actually asks for them.
        Set<String> detected = job.skillsDetected().stream()
                .map(value -> value.toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
        String jobText = phraseText(job.title() + " " + (job.description() == null ? "" : job.description()));
        long matched = pool.stream()
                .filter(skill -> detected.contains(skill) || phraseIn(jobText, skill))
                .count();
        if (matched >= 2) {
            return true;
        }
        // One matched skill keeps the job when the title is a target/adjacent role: exact-ish
        // similarity, a meaningful shared title word, or the title naming a required skill
        // ("React Developer" for a candidate whose skills include React).
        if (matched >= 1 && (titleMatches(job.title(), request.targetTitles())
                || meaningfulOverlap(job.title(), request.targetTitles())
                || titleMentionsSkill(job.title(), request.requiredSkills()))) {
            return true;
        }
        // An exact/near-exact niche title ("Electrical Engineer") is itself strong evidence
        // even when neither side's tools are in the catalog; generic titles never qualify here
        // because meaningfulOverlap strips their filler words to nothing.
        return matched == 0 && titleMatches(job.title(), request.targetTitles())
                && meaningfulOverlap(job.title(), request.targetTitles());
    }

    private static String phraseText(String value) {
        return " " + value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").replaceAll("\\s+", " ").strip() + " ";
    }

    private static boolean phraseIn(String paddedText, String skill) {
        String phrase = phraseText(skill);
        return phrase.strip().length() >= 3 && paddedText.contains(phrase);
    }

    private static boolean isSeniorTitle(String title) {
        return !java.util.Collections.disjoint(tokens(title), SENIOR_WORDS);
    }

    private static int minRequiredYears(String hint) {
        if (hint == null || hint.isBlank()) {
            return 0;
        }
        Matcher matcher = YEARS.matcher(hint);
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : 0;
    }

    private static boolean titleMentionsSkill(String title, java.util.List<String> requiredSkills) {
        Set<String> titleTokens = tokens(title);
        for (String skill : requiredSkills) {
            Set<String> skillTokens = tokens(skill);
            if (!skillTokens.isEmpty() && titleTokens.containsAll(skillTokens)) {
                return true;
            }
        }
        return false;
    }

    private static boolean meaningfulOverlap(String title, java.util.List<String> targetTitles) {
        Set<String> jobTokens = tokens(title);
        jobTokens.removeAll(GENERIC_TITLE_WORDS);
        if (jobTokens.isEmpty()) {
            return false;
        }
        for (String target : targetTitles) {
            Set<String> targetTokens = tokens(target);
            targetTokens.removeAll(GENERIC_TITLE_WORDS);
            if (!java.util.Collections.disjoint(jobTokens, targetTokens)) {
                return true;
            }
        }
        return false;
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
        Set<String> found = NON_ALNUM.splitAsStream(value.toLowerCase(Locale.ROOT))
                .filter(token -> !token.isEmpty())
                .collect(Collectors.toSet());
        // Synonym canonical tokens so differently-worded titles still overlap:
        // "AI Engineer" vs "Machine Learning Engineer", "front-end" vs "Frontend", QA vs Tester.
        // Keep in sync with TitleMatcher.tokens (matching-service).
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
        if (found.contains("embedded") || found.contains("firmware")) {
            found.add("embedded");
            found.add("firmware");
        }
        if (found.contains("electrical") || found.contains("electronics") || found.contains("electronic")) {
            found.add("electrical");
            found.add("electronics");
        }
        if (found.contains("support") || found.contains("helpdesk")
                || (found.contains("help") && found.contains("desk"))) {
            found.add("support");
            found.add("helpdesk");
        }
        return found;
    }
}
