package com.jobpulse.resume;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Splits resume lines into sections using common heading variants. */
final class ResumeSections {

    enum Section { SUMMARY, SKILLS, PROJECTS, EXPERIENCE, EDUCATION, OTHER }

    record Line(String text, Section section) {
    }

    private static final Map<String, Section> HEADINGS = Map.ofEntries(
            Map.entry("summary", Section.SUMMARY),
            Map.entry("professional summary", Section.SUMMARY),
            Map.entry("career summary", Section.SUMMARY),
            Map.entry("profile", Section.SUMMARY),
            Map.entry("objective", Section.SUMMARY),
            Map.entry("career objective", Section.SUMMARY),
            Map.entry("about", Section.SUMMARY),
            Map.entry("about me", Section.SUMMARY),
            Map.entry("skills", Section.SKILLS),
            Map.entry("technical skills", Section.SKILLS),
            Map.entry("core skills", Section.SKILLS),
            Map.entry("key skills", Section.SKILLS),
            Map.entry("skill set", Section.SKILLS),
            Map.entry("technical skill set", Section.SKILLS),
            Map.entry("technologies", Section.SKILLS),
            Map.entry("technical expertise", Section.SKILLS),
            Map.entry("areas of expertise", Section.SKILLS),
            Map.entry("core competencies", Section.SKILLS),
            Map.entry("technical competencies", Section.SKILLS),
            Map.entry("domain expertise", Section.SKILLS),
            Map.entry("functional skills", Section.SKILLS),
            Map.entry("tools", Section.SKILLS),
            Map.entry("tools and technologies", Section.SKILLS),
            Map.entry("tools & technologies", Section.SKILLS),
            Map.entry("skills and expertise", Section.SKILLS),
            Map.entry("skills & expertise", Section.SKILLS),
            Map.entry("projects", Section.PROJECTS),
            Map.entry("academic projects", Section.PROJECTS),
            Map.entry("personal projects", Section.PROJECTS),
            Map.entry("key projects", Section.PROJECTS),
            Map.entry("major projects", Section.PROJECTS),
            Map.entry("project experience", Section.PROJECTS),
            Map.entry("experience", Section.EXPERIENCE),
            Map.entry("work experience", Section.EXPERIENCE),
            Map.entry("professional experience", Section.EXPERIENCE),
            Map.entry("employment", Section.EXPERIENCE),
            Map.entry("employment history", Section.EXPERIENCE),
            Map.entry("work history", Section.EXPERIENCE),
            Map.entry("internship", Section.EXPERIENCE),
            Map.entry("internships", Section.EXPERIENCE),
            Map.entry("internship experience", Section.EXPERIENCE),
            Map.entry("experience and internships", Section.EXPERIENCE),
            Map.entry("professional experience and internships", Section.EXPERIENCE),
            Map.entry("training", Section.EXPERIENCE),
            Map.entry("training and experience", Section.EXPERIENCE),
            Map.entry("training & experience", Section.EXPERIENCE),
            Map.entry("trainings", Section.EXPERIENCE),
            Map.entry("certifications", Section.OTHER),
            Map.entry("certification", Section.OTHER),
            Map.entry("education", Section.EDUCATION),
            Map.entry("academic background", Section.EDUCATION),
            Map.entry("academics", Section.EDUCATION),
            Map.entry("educational qualifications", Section.EDUCATION),
            Map.entry("education and qualifications", Section.EDUCATION),
            Map.entry("qualifications", Section.EDUCATION),
            Map.entry("academic details", Section.EDUCATION));

    private ResumeSections() {
    }

    static List<Line> split(List<String> lines) {
        List<Line> result = new ArrayList<>();
        Section current = Section.OTHER;
        for (String line : lines) {
            Section heading = HEADINGS.get(normalize(line));
            if (heading != null) {
                current = heading;
                continue;
            }
            result.add(new Line(line, current));
        }
        return result;
    }

    private static String normalize(String line) {
        return line.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z&/ ]", " ")
                .replaceAll("\\s+", " ")
                .strip();
    }
}
