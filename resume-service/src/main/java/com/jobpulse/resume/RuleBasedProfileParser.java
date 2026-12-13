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
            + "|consultant|architect|scientist|intern|student|administrator)\\b");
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
        Set<String> skillNames = new LinkedHashSet<>(skills.skills().stream().map(Skill::name).toList());
        Locations.Resolved place = locations.resolve(text == null ? "" : text);
        String name = findName(lines);

        return new Profile(
                name,
                contact,
                findHeadline(lines, name),
                months,
                months < 12,
                titleRules.titles(skillNames),
                skills.skills(),
                parseEducation(lines),
                parseProjects(lines),
                history,
                place.country(),
                place.state(),
                place.preferredLocations(),
                searchKeywords(skills));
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
                    && ROLE.matcher(line.text()).find()) {
                return line.text();
            }
        }
        return null;
    }

    private Skills extractSkills(List<Line> lines) {
        Map<String, SkillBuild> found = new LinkedHashMap<>();
        for (Line line : lines) {
            for (SkillEntry entry : skillMatcher.find(line.text())) {
                found.computeIfAbsent(entry.name(), name -> new SkillBuild(entry)).note(line);
            }
        }
        List<Skill> skills = found.values().stream()
                .map(SkillBuild::toSkill)
                .sorted(Comparator.comparingInt((Skill skill) -> levelRank(skill.level())).reversed()
                        .thenComparing(Skill::name))
                .toList();
        Map<String, Integer> counts = new LinkedHashMap<>();
        found.forEach((name, build) -> counts.put(name, build.count));
        return new Skills(skills, counts);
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
                if (title != null) {
                    bullets.add(bulletText(text));
                }
                continue;
            }
            DateRange range = findRange(text);
            if (range != null) {
                addEntry(history, title, company, start, end, months, bullets);
                List<String> parts = new ArrayList<>(headers);
                String leftover = withoutRange(text, range);
                if (!leftover.isBlank()) {
                    parts.add(leftover);
                }
                String[] titleCompany = titleAndCompany(parts);
                title = titleCompany[0];
                company = titleCompany[1];
                start = range.start();
                end = range.end();
                months = range.months();
                bullets = new ArrayList<>();
                headers = new ArrayList<>();
            } else {
                addEntry(history, title, company, start, end, months, bullets);
                title = null;
                company = null;
                bullets = new ArrayList<>();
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
            return split.length > 1 ? split : new String[] {split[0], ""};
        }
        return new String[] {parts.get(0), parts.get(1)};
    }

    private static String withoutRange(String line, DateRange range) {
        String leftover = line.substring(0, range.startIndex()) + " " + line.substring(range.endIndex());
        leftover = leftover.replaceAll("[|,;·•]+", " ").replaceAll("\\s+", " ").strip();
        return leftover.chars().anyMatch(Character::isLetterOrDigit) ? leftover : "";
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
