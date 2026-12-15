package com.jobpulse.resume;

import com.jobpulse.common.Locations;

import com.jobpulse.common.skills.SkillEntry;
import com.jobpulse.common.skills.SkillMatcher;
import com.jobpulse.resume.ResumeSections.Line;
import com.jobpulse.resume.ResumeSections.Section;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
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
 * Deterministic, offline parser that implements section 7.2. It works on PII-stripped text
 * and receives the contact block extracted from the raw text separately.
 */
@Component
public class RuleBasedProfileParser {

    private static final String MONTH = "(?:Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|Jun(?:e)?"
            + "|Jul(?:y)?|Aug(?:ust)?|Sep(?:t(?:ember)?)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)";
    private static final String YEAR = "(?:19|20)\\d{2}";
    private static final String MONTH_YEAR = "(?:" + MONTH + "\\.?\\s*)?" + YEAR;

    private static final Pattern SHARED_YEAR_RANGE = Pattern.compile(
            "(?i)\\b(" + MONTH + ")\\s*[-–—]\\s*(" + MONTH + ")\\s+(" + YEAR + ")\\b");
    private static final Pattern OPEN_RANGE = Pattern.compile(
            "(?i)\\b(" + MONTH_YEAR + ")\\s+(?:to|till)\\s+date\\b");
    private static final Pattern FULL_RANGE = Pattern.compile(
            "(?i)\\b(" + MONTH_YEAR + ")\\s*(?:[-–—]|\\bto\\b)\\s*("
                    + MONTH_YEAR + "|present|current|now|ongoing)\\b");
    private static final Pattern SIMPLE_DATE = Pattern.compile("(?i)(" + MONTH + ")?\\.?\\s*(" + YEAR + ")");
    private static final Pattern OPEN_END = Pattern.compile("(?i)\\b(?:present|current|now|ongoing)\\b");

    private static final Pattern DEGREE = Pattern.compile("(?i)\\b(?:b\\.?\\s?tech|b\\.e\\.?|m\\.?\\s?tech"
            + "|m\\.e\\.?|bachelor(?:'s)?|master(?:'s)?|mca|bca|b\\.?sc|m\\.?sc|mba|phd|doctorate|diploma"
            + "|b\\.?com|m\\.?com)\\b");
    private static final Pattern INSTITUTION = Pattern.compile(
            "(?i)\\b(?:university|college|institute|school|academy|iit|nit|iiit|bits)\\b");
    private static final Pattern FOUR_DIGIT_YEAR = Pattern.compile("\\b(?:19|20)\\d{2}\\b");
    private static final Pattern ROLE = Pattern.compile("(?i)\\b(?:developer|engineer|analyst|designer|manager"
            + "|consultant|architect|scientist|intern|student|administrator|tester|executive|specialist"
            + "|officer|associate|writer|editor|marketer|accountant|researcher|strategist|coordinator"
            + "|assistant|advisor|adviser|lead|trainee|teacher|trainer|technician|supervisor|representative"
            + "|agent|operator|lawyer|nurse|engineering|technologist|electrician|mechanic|instructor"
            + "|professor|lecturer|pharmacist|therapist|counselor|counsellor|banker|auditor|inspector"
            + "|surveyor|planner)\\b");
    // Bare acronym titles ("SDE", "HRBP") have no role word but are still titles, not sentences.
    private static final Pattern ACRONYM = Pattern.compile("[A-Z][A-Z0-9+#.]{1,9}");
    private static final Pattern NAME_WORD = Pattern.compile("[A-Za-z][A-Za-z.'-]*");
    private static final Pattern BULLET_CHARS = Pattern.compile("^[•▪◦●*\\-–]+\\s*");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final int MAX_EVIDENCE = 120;

    private final SkillMatcher skillMatcher;
    private final Locations locations;
    private final TitleRules titleRules;

    public RuleBasedProfileParser(SkillMatcher skillMatcher, Locations locations, TitleRules titleRules) {
        this.skillMatcher = skillMatcher;
        this.locations = locations;
        this.titleRules = titleRules;
    }

    public Profile parse(String text, Contact contact) {
        List<Line> lines = sectionLines(text);
        Skills skills = extractSkills(lines);
        List<WorkHistory> history = parseExperience(lines, Section.EXPERIENCE);
        int months = history.stream().mapToInt(WorkHistory::months).sum();
        Locations.Resolved place = locations.resolve(text == null ? "" : text);
        String name = findName(lines);
        String headline = findHeadline(lines, name);

        return new Profile(
                name,
                contact,
                headline,
                months,
                months < 12,
                titles(headline, skills.skills()),
                skills.skills(),
                parseEducation(lines),
                parseProjects(lines),
                history,
                place.country(),
                place.state(),
                place.preferredLocations(),
                searchKeywords(skills));
    }

    /** Headline role first (primary), then every skill-inferred adjacent title (see TitleRules). */
    private List<String> titles(String headline, List<Skill> skills) {
        LinkedHashSet<String> titles = new LinkedHashSet<>();
        String primary = headlineTitle(headline);
        if (primary != null) {
            titles.add(primary);
        }
        titles.addAll(titleRules.titles(skills));
        if (titles.isEmpty()) {
            return List.of("Software Engineer");
        }
        return titles.stream().limit(6).toList();
    }

    /** Short role phrase from the headline line ("Java Full Stack Developer | Bengaluru" -> first part). */
    private static String headlineTitle(String headline) {
        if (headline == null) {
            return null;
        }
        String candidate = headline.split("\\|", 2)[0].strip().replaceAll("[.,;:]+$", "").strip();
        String[] words = candidate.split("\\s+");
        if (candidate.length() > 40 || words.length > 5 || FOUR_DIGIT_YEAR.matcher(candidate).find()
                || candidate.contains("http")
                || !(ROLE.matcher(candidate).find() || ACRONYM.matcher(candidate).matches())) {
            return null;
        }
        return candidate;
    }

    private static List<Line> sectionLines(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        List<String> raw = new ArrayList<>();
        for (String line : text.split("\\R")) {
            String stripped = line.strip();
            if (!stripped.isBlank() && stripped.chars().anyMatch(Character::isLetterOrDigit)) {
                raw.add(stripped);
            }
        }
        return ResumeSections.split(raw);
    }

    private static String findName(List<Line> lines) {
        for (Line line : lines) {
            if (line.section() != Section.OTHER) {
                return null;
            }
            if (looksLikeName(line.text())) {
                return line.text();
            }
        }
        return null;
    }

    private static boolean looksLikeName(String text) {
        if (text.length() > 40 || FOUR_DIGIT_YEAR.matcher(text).find()) {
            return false;
        }
        String[] words = text.split("\\s+");
        if (words.length < 2 || words.length > 4) {
            return false;
        }
        for (String word : words) {
            if (!NAME_WORD.matcher(word).matches()) {
                return false;
            }
        }
        return true;
    }

    private static String findHeadline(List<Line> lines, String name) {
        for (Line line : lines) {
            if (line.section() == Section.OTHER
                    && line.text().length() <= 80
                    && !line.text().equals(name)
                    && (ROLE.matcher(line.text()).find() || ACRONYM.matcher(line.text()).matches())) {
                return line.text();
            }
        }
        return null;
    }

    // Free-text skills from skills sections, for tools the catalog does not know yet (any track).
    private static final int MAX_FREE_SKILLS = 25;
    private static final Set<String> FREE_TEXT_STOP = Set.of("skills", "technical skills", "core skills",
            "tools", "technologies", "software", "hardware", "languages", "programming languages",
            "operating systems", "and", "etc", "various");

    private Skills extractSkills(List<Line> lines) {
        Map<String, SkillBuild> found = new LinkedHashMap<>();
        for (Line line : lines) {
            for (SkillEntry entry : skillMatcher.find(line.text())) {
                found.computeIfAbsent(entry.name(), name -> new SkillBuild(entry)).note(line);
            }
        }
        Set<String> taken = new LinkedHashSet<>();
        found.keySet().forEach(name -> taken.add(name.toLowerCase(Locale.ROOT)));
        addFreeTextSkills(lines, found, taken);
        List<Skill> skills = found.values().stream()
                .map(SkillBuild::toSkill)
                .sorted(Comparator.comparingInt((Skill skill) -> levelRank(skill.level())).reversed()
                        .thenComparing(Skill::name))
                .toList();
        Map<String, Integer> counts = new LinkedHashMap<>();
        found.forEach((name, build) -> counts.put(name, build.count));
        return new Skills(skills, counts);
    }

    /** Skills-section phrases the catalog missed ("CAN Bus", "PLC Programming") become skills too. */
    private static void addFreeTextSkills(List<Line> lines, Map<String, SkillBuild> found, Set<String> taken) {
        int added = 0;
        for (Line line : lines) {
            if (line.section() != Section.SKILLS || added >= MAX_FREE_SKILLS) {
                continue;
            }
            for (String phrase : freePhrases(line.text())) {
                String lower = phrase.toLowerCase(Locale.ROOT);
                if (!taken.add(lower) || allWordsTaken(lower, taken)) {
                    continue;
                }
                SkillBuild build = new SkillBuild(new SkillEntry(phrase, "tool", List.of()));
                build.note(line);
                found.put(phrase, build);
                if (++added >= MAX_FREE_SKILLS) {
                    break;
                }
            }
        }
    }

    private static boolean allWordsTaken(String lowerPhrase, Set<String> taken) {
        String[] words = lowerPhrase.split("\\s+");
        if (words.length < 2) {
            return false;
        }
        for (String word : words) {
            if (!taken.contains(word)) {
                return false;
            }
        }
        return true;
    }

    private static List<String> freePhrases(String text) {
        List<String> phrases = new ArrayList<>();
        String cleaned = BULLET_CHARS.matcher(text).replaceAll("");
        for (String part : cleaned.split("[,;|•·]")) {
            String phrase = part.strip();
            int colon = phrase.indexOf(':');
            if (colon > 0 && colon < 40) {
                String label = phrase.substring(0, colon).strip();
                if (label.split("\\s+").length <= 3 && label.matches("[A-Za-z &/]+")) {
                    phrase = phrase.substring(colon + 1).strip();
                }
            }
            phrase = phrase.replaceAll("(?i)\\s*\\(\\s*(beginner|intermediate|advanced|expert|proficient)\\s*\\)\\s*$", "")
                    .replaceAll("(?i)\\s+[-–—]\\s*(beginner|intermediate|advanced|expert|proficient)\\s*$", "")
                    .replaceAll("[.,;]+$", "").strip();
            if (validSkillPhrase(phrase)) {
                phrases.add(phrase);
            }
        }
        return phrases;
    }

    private static boolean validSkillPhrase(String phrase) {
        if (phrase.length() < 2 || phrase.length() > 40 || phrase.split("\\s+").length > 4
                || FOUR_DIGIT_YEAR.matcher(phrase).find() || phrase.contains("@")
                || phrase.toLowerCase(Locale.ROOT).contains("http")) {
            return false;
        }
        String lower = phrase.toLowerCase(Locale.ROOT);
        if (FREE_TEXT_STOP.contains(lower) || lower.startsWith("and ") || lower.startsWith("the ")
                || lower.contains("knowledge") || lower.endsWith("years")) {
            return false;
        }
        return phrase.matches(".*[A-Za-z].*") && !phrase.matches("\\d+([.,]\\d+)?");
    }

    private static List<String> searchKeywords(Skills skills) {
        Comparator<Skill> order = Comparator
                .comparingInt((Skill skill) -> levelRank(skill.level())).reversed()
                .thenComparing(Comparator.comparingInt(
                        (Skill skill) -> skills.counts().getOrDefault(skill.name(), 0)).reversed())
                .thenComparing(Skill::name);
        return skills.skills().stream()
                .sorted(order)
                .limit(6)
                .map(skill -> skill.name().toLowerCase(Locale.ROOT))
                .toList();
    }

    private static int levelRank(String level) {
        return switch (level) {
            case "advanced" -> 3;
            case "intermediate" -> 2;
            default -> 1;
        };
    }

    private static List<WorkHistory> parseExperience(List<Line> lines, Section section) {
        List<WorkHistory> history = new ArrayList<>();
        List<String> headers = new ArrayList<>();
        List<String> pendingBullets = new ArrayList<>();
        String title = null;
        String company = null;
        String start = null;
        String end = null;
        int months = 0;
        List<String> bullets = new ArrayList<>();
        for (Line line : lines) {
            if (line.section() != section) {
                continue;
            }
            String text = line.text();
            if (isBullet(text)) {
                // Bullets can precede the date line that establishes the entry (common in PDFs).
                (title != null ? bullets : pendingBullets).add(bulletText(text));
                continue;
            }
            DateRange range = findRange(text);
            if (range != null) {
                addEntry(history, title, company, start, end, months, bullets);
                // Packed lines carry bullets inline after bullet glyphs in the same extracted line.
                String rawCore = text.substring(0, range.startIndex()) + " " + text.substring(range.endIndex());
                List<String> segments = inlineSegments(rawCore);
                List<String> parts = new ArrayList<>(headers);
                if (!segments.isEmpty()) {
                    String headerText = segments.get(0).replaceAll("^[\\s|,;]+", "")
                            .replaceAll("[\\s|,;]+$", "").strip();
                    if (!headerText.isEmpty()) {
                        parts.add(headerText);
                    }
                }
                String[] titleCompany = titleAndCompany(parts);
                title = titleCompany[0];
                company = titleCompany[1];
                start = range.start();
                end = range.end();
                months = range.months();
                bullets = new ArrayList<>(pendingBullets);
                for (int s = 1; s < segments.size(); s++) {
                    bullets.add(segments.get(s));
                }
                pendingBullets = new ArrayList<>();
                headers = new ArrayList<>();
            } else {
                // A stack line between the date line and the bullets must not flush the open entry.
                if (isStackLine(text) && (title != null || !headers.isEmpty())) {
                    continue;
                }
                List<String> target = title != null && !bullets.isEmpty() ? bullets
                        : !pendingBullets.isEmpty() ? pendingBullets : null;
                if (target != null && !text.isEmpty() && Character.isLowerCase(text.codePointAt(0))) {
                    int last = target.size() - 1;
                    target.set(last, target.get(last) + " " + text);
                    continue;
                }
                addEntry(history, title, company, start, end, months, bullets);
                title = null;
                company = null;
                start = null;
                end = null;
                months = 0;
                bullets = new ArrayList<>();
                headers = new ArrayList<>();
                headers.add(text);
            }
        }
        addEntry(history, title, company, start, end, months, bullets);
        return history;
    }

    private static void addEntry(List<WorkHistory> history, String title, String company, String start,
            String end, int months, List<String> bullets) {
        if (title != null) {
            history.add(new WorkHistory(title, company, start, end, months, List.copyOf(bullets)));
        }
    }

    private List<ProjectEntry> parseProjects(List<Line> lines) {
        List<ProjectEntry> projects = new ArrayList<>();
        List<String> block = new ArrayList<>();
        List<String> bullets = new ArrayList<>();
        String header = null;
        for (Line line : lines) {
            if (line.section() != Section.PROJECTS) {
                continue;
            }
            String text = line.text();
            if (isBullet(text)) {
                if (header != null) {
                    bullets.add(bulletText(text));
                    block.add(text);
                }
                continue;
            }
            // Wrapped PDF lines continue the previous bullet (or header) instead of starting a new project.
            if (header != null && !text.isEmpty() && Character.isLowerCase(text.codePointAt(0))) {
                if (!bullets.isEmpty()) {
                    int last = bullets.size() - 1;
                    bullets.set(last, bullets.get(last) + " " + text);
                } else {
                    header = header + " " + text;
                }
                block.add(text);
                continue;
            }
            if (header != null) {
                projects.add(project(header, block, bullets));
            }
            header = text;
            bullets = new ArrayList<>();
            block = new ArrayList<>();
            block.add(text);
        }
        if (header != null) {
            projects.add(project(header, block, bullets));
        }
        return projects;
    }

    private ProjectEntry project(String header, List<String> block, List<String> bullets) {
        String[] headerParts = header.split("\\|", 2);
        String name = headerParts[0].strip();
        String summary = headerParts.length > 1 ? headerParts[1].strip() : "";
        List<String> tech = skillMatcher.find(String.join(" ", block)).stream()
                .map(SkillEntry::name)
                .distinct()
                .toList();
        return new ProjectEntry(name, tech, summary, List.copyOf(bullets));
    }

    private static List<Education> parseEducation(List<Line> lines) {
        List<Education> education = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).section() != Section.EDUCATION || !DEGREE.matcher(lines.get(i).text()).find()) {
                continue;
            }
            // Flattened lines ("B.E. in CSE, State University Graduated 2024") carry institution inline.
            String degree = lines.get(i).text();
            String institution = null;
            int comma = degree.indexOf(',');
            if (comma > 0) {
                String rest = degree.substring(comma + 1).strip()
                        .replaceAll("(?i)\\b(Graduated|Passed|Batch of|Year)\\b", "")
                        .replaceAll("[,\\s]*\\d{4}\\s*$", "")
                        .replaceAll("\\s+", " ").strip();
                degree = degree.substring(0, comma).strip();
                institution = rest.isBlank() ? null : rest;
            }
            List<Integer> years = new ArrayList<>();
            for (int j = Math.max(0, i - 1); j <= Math.min(lines.size() - 1, i + 2); j++) {
                if (lines.get(j).section() != Section.EDUCATION) {
                    continue;
                }
                String nearby = lines.get(j).text();
                if (institution == null && INSTITUTION.matcher(nearby).find()) {
                    institution = nearby;
                }
                Matcher yearMatcher = FOUR_DIGIT_YEAR.matcher(nearby);
                while (yearMatcher.find()) {
                    years.add(Integer.valueOf(yearMatcher.group()));
                }
            }
            // A single year on the line ("Graduated 2024") is the graduation year, not the start.
            Integer startYear = years.size() == 1 ? null : years.isEmpty() ? null : years.get(0);
            Integer endYear = years.isEmpty() ? null : years.size() == 1 ? years.get(0) : years.get(1);
            education.add(new Education(degree, institution, startYear, endYear));
        }
        return education;
    }

    private static String[] titleAndCompany(List<String> parts) {
        if (parts.isEmpty()) {
            return new String[] {"", ""};
        }
        if (parts.size() == 1) {
            String[] split = parts.get(0).split("\\s+(?:\\||at|@)\\s+", 2);
            if (split.length > 1) {
                return split;
            }
            // Packed one-liners separate title and company with a comma ("Title, Company Jun 2023 - Aug 2023").
            String[] comma = parts.get(0).split(",\\s+", 2);
            return comma.length > 1 ? comma : new String[] {parts.get(0), ""};
        }
        return new String[] {parts.get(0), parts.get(1)};
    }

    private static List<String> inlineSegments(String rawCore) {
        List<String> segments = new ArrayList<>();
        for (String part : rawCore.split("[•▪◦●]")) {
            String cleaned = SPACES.matcher(part).replaceAll(" ").strip();
            if (!cleaned.isEmpty()) {
                segments.add(cleaned);
            }
        }
        return segments;
    }

    private static DateRange findRange(String line) {
        Matcher shared = SHARED_YEAR_RANGE.matcher(line);
        if (shared.find()) {
            YearMonth start = monthYear(shared.group(1) + " " + shared.group(3), false);
            YearMonth end = monthYear(shared.group(2) + " " + shared.group(3), true);
            return range(start, end, false, shared.start(), shared.end());
        }
        Matcher open = OPEN_RANGE.matcher(line);
        if (open.find()) {
            YearMonth start = monthYear(open.group(1), false);
            return range(start, YearMonth.now(), true, open.start(), open.end());
        }
        Matcher full = FULL_RANGE.matcher(line);
        if (full.find()) {
            YearMonth start = monthYear(full.group(1), false);
            boolean openEnd = OPEN_END.matcher(full.group(2)).matches();
            YearMonth end = openEnd ? YearMonth.now() : monthYear(full.group(2), true);
            return range(start, end, openEnd, full.start(), full.end());
        }
        return null;
    }

    private static DateRange range(YearMonth start, YearMonth end, boolean openEnd, int startIndex, int endIndex) {
        if (start == null || end == null) {
            return null;
        }
        long months = ChronoUnit.MONTHS.between(start, end) + 1;
        int safe = months < 0 ? 0 : (int) Math.min(months, 1200);
        return new DateRange(start.toString(), openEnd ? "present" : end.toString(), safe, startIndex, endIndex);
    }

    private static YearMonth monthYear(String text, boolean end) {
        Matcher matcher = SIMPLE_DATE.matcher(text.strip());
        if (!matcher.find()) {
            return null;
        }
        int year = Integer.parseInt(matcher.group(2));
        int month = matcher.group(1) == null ? (end ? 12 : 1) : monthNumber(matcher.group(1));
        return YearMonth.of(year, month);
    }

    private static int monthNumber(String name) {
        return switch (name.toLowerCase(Locale.ROOT).substring(0, 3)) {
            case "jan" -> 1;
            case "feb" -> 2;
            case "mar" -> 3;
            case "apr" -> 4;
            case "may" -> 5;
            case "jun" -> 6;
            case "jul" -> 7;
            case "aug" -> 8;
            case "sep" -> 9;
            case "oct" -> 10;
            case "nov" -> 11;
            default -> 12;
        };
    }

    private static boolean isBullet(String line) {
        String text = line.strip();
        if (text.isEmpty()) {
            return false;
        }
        return "•▪◦●*".indexOf(text.charAt(0)) >= 0 || text.startsWith("- ") || text.startsWith("– ");
    }

    /** "MongoDB, Express.js, React, Node.js" — comma tokens that are short phrases, none ending a sentence. */
    private static boolean isStackLine(String text) {
        if (!text.contains(",") && !text.contains("|")) {
            return false;
        }
        List<String> tokens = new ArrayList<>();
        for (String part : text.split("[,|]")) {
            if (!part.isBlank()) {
                tokens.add(part.strip());
            }
        }
        return tokens.size() >= 3
                && tokens.stream().noneMatch(token -> token.endsWith(".") || token.split("\\s+").length > 3);
    }

    private static String bulletText(String line) {
        return SPACES.matcher(BULLET_CHARS.matcher(line.strip()).replaceFirst("")).replaceAll(" ").strip();
    }

    private static String evidence(String line) {
        String text = SPACES.matcher(line).replaceAll(" ").strip();
        return text.length() <= MAX_EVIDENCE ? text : text.substring(0, MAX_EVIDENCE).strip();
    }

    private record DateRange(String start, String end, int months, int startIndex, int endIndex) {
    }

    private record Skills(List<Skill> skills, Map<String, Integer> counts) {
    }

    /** Mutable per-skill accumulator; keeps the first line as evidence and counts mentions. */
    private static final class SkillBuild {

        private final SkillEntry entry;
        private int count;
        private boolean experienced;
        private String evidence;

        private SkillBuild(SkillEntry entry) {
            this.entry = entry;
        }

        private void note(Line line) {
            count++;
            if (line.section() == Section.PROJECTS || line.section() == Section.EXPERIENCE) {
                experienced = true;
            }
            if (evidence == null) {
                evidence = evidence(line.text());
            }
        }

        private Skill toSkill() {
            return new Skill(entry.name(), entry.category(), experienced ? "intermediate" : "beginner", evidence);
        }
    }
}
