package com.jobpulse.render;

import com.jobpulse.common.dto.FullProfileDto;
import com.jobpulse.common.dto.TailorResponseDto;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

/**
 * Prepared one-page layout (spec 14.3): cleaned strings in header/Summary/Skills/Experience/Projects/Education
 * order, measured with Helvetica widths (Arial-equivalent), trimmed until it fits one page. Education is never
 * dropped and experience entries keep at least two bullets.
 */
final class RenderPlan {

    enum Kind { NAME, HEADLINE, CONTACT, HEADING, BODY, ENTRY, BULLET }

    record Line(Kind kind, String text) {
    }

    record PageSpec(double widthPt, double heightPt) {
        long widthDxa() {
            return Math.round(widthPt * 20);
        }

        long heightDxa() {
            return Math.round(heightPt * 20);
        }

        static PageSpec forCountry(String country) {
            String c = country == null ? "" : country.trim().toUpperCase(Locale.ROOT);
            boolean letter = Set.of("US", "USA", "UNITED STATES", "CA", "CANADA").contains(c);
            PDRectangle r = letter ? PDRectangle.LETTER : PDRectangle.A4;
            return new PageSpec(r.getWidth(), r.getHeight());
        }
    }

    static final class Entry {
        String line = "";
        final List<String> bullets = new ArrayList<>();
    }

    static final double MARGIN_PT = 0.7 * 72;
    static final double NAME_SIZE = 14.0;
    static final double BULLET_INDENT_PT = 14.0;

    private static final PDFont HELVETICA = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private static final PDFont HELVETICA_BOLD = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);

    boolean pdf;
    PageSpec page = PageSpec.forCountry(null);
    double fontSize = 10.5;
    String name = "";
    String headline = "";
    String contactLine = "";
    String summary = "";
    final List<String> skillLines = new ArrayList<>();
    final List<Entry> experience = new ArrayList<>();
    final List<Entry> projects = new ArrayList<>();
    final List<String> educationLines = new ArrayList<>();
    List<String> keywords = List.of();

    static RenderPlan build(TailorResponseDto.Resume resume, FullProfileDto profile,
            List<String> coveredKeywords, boolean pdf) {
        RenderPlan plan = new RenderPlan();
        plan.pdf = pdf;
        plan.page = PageSpec.forCountry(profile == null ? null : profile.country());
        if (coveredKeywords != null) {
            List<String> keys = new ArrayList<>();
            for (String k : coveredKeywords) {
                if (k != null && !k.isBlank()) {
                    keys.add(k.toLowerCase(Locale.ROOT));
                }
            }
            plan.keywords = keys;
        }
        TailorResponseDto.Resume r = resume == null
                ? new TailorResponseDto.Resume("", "", List.of(), List.of(), List.of(), List.of()) : resume;
        plan.name = plan.safe(profile == null ? "" : profile.fullName());
        plan.headline = plan.safe(r.headline());
        plan.contactLine = contactLine(profile, plan);
        plan.summary = plan.safe(r.summary());
        for (TailorResponseDto.SkillGroup group : r.skills()) {
            String items = plan.joinCleaned(group.items());
            if (items.isEmpty()) {
                continue;
            }
            String label = plan.safe(group.group());
            plan.skillLines.add(label.isEmpty() ? items : label + ": " + items);
        }
        for (TailorResponseDto.Experience e : r.experience()) {
            Entry entry = new Entry();
            entry.line = RenderText.joinNonBlank(
                    List.of(plan.safe(e.company()), plan.safe(e.title()),
                            plan.safe(RenderText.period(e.start(), e.end()))),
                    " | ");
            entry.bullets.addAll(plan.preparedBullets(e.bullets()));
            plan.experience.add(entry);
        }
        for (TailorResponseDto.Project p : r.projects()) {
            Entry entry = new Entry();
            entry.line = RenderText.joinNonBlank(
                    List.of(plan.safe(p.name()), plan.joinCleaned(p.techStack()), plan.safe(p.dates()),
                            plan.joinCleaned(p.links())), " | ");
            entry.bullets.addAll(plan.preparedBullets(p.bullets()));
            plan.projects.add(entry);
        }
        for (TailorResponseDto.Education e : r.education()) {
            String line = RenderText.joinNonBlank(
                    List.of(plan.safe(e.degree()), plan.safe(e.institution()),
                            plan.safe(RenderText.years(e.startYear(), e.endYear()))),
                    " | ");
            if (!line.isEmpty()) {
                plan.educationLines.add(line);
            }
        }
        plan.fit();
        return plan;
    }

    private static String contactLine(FullProfileDto profile, RenderPlan plan) {
        if (profile == null || profile.contact() == null) {
            return "";
        }
        FullProfileDto.Contact contact = profile.contact();
        List<String> parts = new ArrayList<>();
        for (String part : List.of(contact.email(), contact.phone(), contact.location())) {
            String cleaned = plan.safe(part);
            if (!cleaned.isEmpty()) {
                parts.add(cleaned);
            }
        }
        int links = 0;
        for (FullProfileDto.Link link : contact.links()) {
            if (links >= 3) {
                break;
            }
            String value = plan.safe(link.url());
            if (value.isEmpty()) {
                value = plan.safe(link.label());
            }
            if (!value.isEmpty()) {
                parts.add(value);
                links++;
            }
        }
        // The contact line must stay on one line (spec 14.3 notepad test): shed trailing parts until it fits.
        while (parts.size() > 1 && width(String.join(" | ", parts), 10.5, false) > plan.usableWidth()) {
            parts.remove(parts.size() - 1);
        }
        return String.join(" | ", parts);
    }

    String safe(String s) {
        return pdf ? RenderText.pdfSafe(s) : RenderText.docxSafe(s);
    }

    private String joinCleaned(List<String> values) {
        List<String> cleaned = new ArrayList<>();
        if (values != null) {
            for (String value : values) {
                String c = safe(value);
                if (!c.isEmpty()) {
                    cleaned.add(c);
                }
            }
        }
        return String.join(", ", cleaned);
    }

    private List<String> preparedBullets(List<String> bullets) {
        List<String> out = new ArrayList<>();
        for (String b : RenderText.numbersFirst(bullets)) {
            String c = safe(b);
            if (!c.isEmpty()) {
                out.add(c);
            }
        }
        return out;
    }

    double sizeOf(Kind kind) {
        return kind == Kind.NAME ? NAME_SIZE : fontSize;
    }

    boolean bold(Kind kind) {
        return kind == Kind.NAME || kind == Kind.HEADING || kind == Kind.ENTRY;
    }

    double leading(Kind kind) {
        return sizeOf(kind) * (kind == Kind.NAME ? 1.2 : 1.25);
    }

    double before(Kind kind) {
        return switch (kind) {
            case HEADING -> 8;
            case ENTRY -> 5;
            default -> 0;
        };
    }

    double after(Kind kind) {
        return switch (kind) {
            case NAME -> 1;
            case HEADLINE -> 2;
            case CONTACT -> 6;
            case HEADING -> 3;
            case BODY -> 2;
            case ENTRY, BULLET -> 1;
        };
    }

    double usableWidth() {
        return page.widthPt() - 2 * MARGIN_PT;
    }

    double usableHeight() {
        return page.heightPt() - 2 * MARGIN_PT;
    }

    List<Line> lines() {
        List<Line> out = new ArrayList<>();
        if (!name.isEmpty()) {
            out.add(new Line(Kind.NAME, name));
        }
        if (!headline.isEmpty()) {
            out.add(new Line(Kind.HEADLINE, headline));
        }
        if (!contactLine.isEmpty()) {
            out.add(new Line(Kind.CONTACT, contactLine));
        }
        if (!summary.isEmpty()) {
            out.add(new Line(Kind.HEADING, "SUMMARY"));
            out.add(new Line(Kind.BODY, summary));
        }
        if (!skillLines.isEmpty()) {
            out.add(new Line(Kind.HEADING, "SKILLS"));
            for (String skill : skillLines) {
                out.add(new Line(Kind.BODY, skill));
            }
        }
        addEntries(out, experience, "EXPERIENCE");
        addEntries(out, projects, "PROJECTS");
        if (!educationLines.isEmpty()) {
            out.add(new Line(Kind.HEADING, "EDUCATION"));
            for (String education : educationLines) {
                out.add(new Line(Kind.BODY, education));
            }
        }
        return out;
    }

    private static void addEntries(List<Line> out, List<Entry> entries, String heading) {
        if (entries.isEmpty()) {
            return;
        }
        out.add(new Line(Kind.HEADING, heading));
        for (Entry entry : entries) {
            if (!entry.line.isEmpty()) {
                out.add(new Line(Kind.ENTRY, entry.line));
            }
            for (String bullet : entry.bullets) {
                out.add(new Line(Kind.BULLET, bullet));
            }
        }
    }

    List<String> wrap(Line line) {
        double avail = usableWidth() - (line.kind() == Kind.BULLET ? BULLET_INDENT_PT : 0);
        return wrap(line.text(), sizeOf(line.kind()), bold(line.kind()), avail);
    }

    static List<String> wrap(String text, double size, boolean bold, double availPt) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isBlank()) {
            out.add("");
            return out;
        }
        StringBuilder current = new StringBuilder();
        for (String word : text.trim().split("\\s+")) {
            if (word.isEmpty()) {
                continue;
            }
            if (width(word, size, bold) > availPt) {
                if (!current.isEmpty()) {
                    out.add(current.toString());
                    current.setLength(0);
                }
                int start = 0;
                while (start < word.length()) {
                    int end = start + 1;
                    while (end <= word.length() && width(word.substring(start, end), size, bold) <= availPt) {
                        end++;
                    }
                    int take = Math.max(start + 1, end - 1);
                    out.add(word.substring(start, take));
                    start = take;
                }
                continue;
            }
            if (current.isEmpty()) {
                current.append(word);
            } else if (width(current + " " + word, size, bold) <= availPt) {
                current.append(' ').append(word);
            } else {
                out.add(current.toString());
                current.setLength(0);
                current.append(word);
            }
        }
        if (!current.isEmpty() || out.isEmpty()) {
            out.add(current.toString());
        }
        return out;
    }

    /** Helvetica text width in points; unencodable DOCX text falls back to an average-width estimate. */
    static double width(String text, double size, boolean bold) {
        try {
            return (bold ? HELVETICA_BOLD : HELVETICA).getStringWidth(text) * size / 1000.0;
        } catch (Exception e) {
            return text.length() * size * 0.5;
        }
    }

    double heightPt() {
        double height = 0;
        for (Line line : lines()) {
            height += before(line.kind()) + wrap(line).size() * leading(line.kind()) + after(line.kind());
            if (height > usableHeight()) {
                return height;
            }
        }
        return height;
    }

    boolean fits() {
        return heightPt() <= usableHeight();
    }

    /** Overflow order (spec 14.3 rule 4): lowest-relevance bullets, projects beyond three, font down to 9.5pt. */
    void fit() {
        for (int i = 0; i < 10000 && !fits(); i++) {
            if (!trimBullet()) {
                break;
            }
        }
        while (!fits() && projects.size() > 3) {
            projects.remove(projects.size() - 1);
        }
        for (double step : new double[] {10.0, 9.5}) {
            if (fits()) {
                break;
            }
            fontSize = step;
        }
        // Pathological resumes only: still guarantee one page, still never dropping Education.
        while (!fits() && !projects.isEmpty()) {
            projects.remove(projects.size() - 1);
        }
        while (!fits() && trimProjectBullet()) {
            // keep trimming
        }
        while (!fits() && experience.size() > 1) {
            experience.remove(experience.size() - 1);
        }
        while (!fits() && !skillLines.isEmpty()) {
            skillLines.remove(skillLines.size() - 1);
        }
        while (!fits() && chopWord()) {
            // keep shortening
        }
    }

    /**
     * Removes the last bullet of one entry (numbers-first order makes that the entry's least relevant bullet;
     * keyword hits break ties). Experience entries keep at least 2 bullets, projects at least 1 here.
     */
    private boolean trimBullet() {
        int bestKind = -1;
        int bestIndex = -1;
        int bestScore = Integer.MAX_VALUE;
        int bestLines = -1;
        int bestSeq = -1;
        int seq = 0;
        for (int pass = 0; pass < 2; pass++) {
            List<Entry> entries = pass == 0 ? experience : projects;
            int minKeep = pass == 0 ? 2 : 1;
            for (int i = 0; i < entries.size(); i++) {
                seq++;
                Entry entry = entries.get(i);
                if (entry.bullets.size() <= minKeep) {
                    continue;
                }
                String bullet = entry.bullets.get(entry.bullets.size() - 1);
                int score = keywordScore(bullet);
                int lines = wrap(bullet, fontSize, false, usableWidth() - BULLET_INDENT_PT).size();
                boolean better = score < bestScore
                        || (score == bestScore && lines > bestLines)
                        || (score == bestScore && lines == bestLines && seq > bestSeq);
                if (better) {
                    bestKind = pass;
                    bestIndex = i;
                    bestScore = score;
                    bestLines = lines;
                    bestSeq = seq;
                }
            }
        }
        if (bestIndex < 0) {
            return false;
        }
        List<String> bullets = (bestKind == 0 ? experience : projects).get(bestIndex).bullets;
        bullets.remove(bullets.size() - 1);
        return true;
    }

    private boolean trimProjectBullet() {
        for (int i = projects.size() - 1; i >= 0; i--) {
            List<String> bullets = projects.get(i).bullets;
            if (!bullets.isEmpty()) {
                bullets.remove(bullets.size() - 1);
                return true;
            }
        }
        return false;
    }

    private boolean chopWord() {
        List<String> target = null;
        int targetIndex = -1;
        String longest = "";
        for (Entry entry : experience) {
            for (int i = 0; i < entry.bullets.size(); i++) {
                if (entry.bullets.get(i).length() > longest.length()) {
                    longest = entry.bullets.get(i);
                    target = entry.bullets;
                    targetIndex = i;
                }
            }
        }
        if (target != null && longest.contains(" ")) {
            target.set(targetIndex, longest.substring(0, longest.lastIndexOf(' ')).trim());
            return true;
        }
        if (summary.contains(" ")) {
            summary = summary.substring(0, summary.lastIndexOf(' ')).trim();
            return true;
        }
        return false;
    }

    private int keywordScore(String bullet) {
        String lower = bullet.toLowerCase(Locale.ROOT);
        int score = 0;
        for (String keyword : keywords) {
            if (lower.contains(keyword)) {
                score++;
            }
        }
        return score;
    }
}
