package com.jobpulse.matching;

import com.jobpulse.common.dto.JobDto;
import com.jobpulse.common.dto.ScoreBreakdownDto;
import com.jobpulse.common.dto.TailorProfileDto;
import com.jobpulse.common.dto.TailorRequestDto;
import com.jobpulse.common.dto.TailorResponseDto;
import java.util.ArrayList;
import java.util.List;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

/**
 * The five read-only tailor tools (spec 14.5), over request data only: no DB, no internet, no writes.
 * Every call is recorded in the trace; the agent stops after {@link #MAX_ITERATIONS} tool calls.
 */
public class TailorTools {

    public static final int MAX_ITERATIONS = 5;

    private final TailorRequestDto request;
    private final List<String> keywords;
    private final KeywordMatcher matcher;
    private final List<TailorResponseDto.ToolTrace> trace = new ArrayList<>();
    private int iterations;

    public TailorTools(TailorRequestDto request, List<String> keywords, KeywordMatcher matcher) {
        this.request = request;
        this.keywords = keywords == null ? List.of() : List.copyOf(keywords);
        this.matcher = matcher;
    }

    public int iterations() {
        return iterations;
    }

    public List<TailorResponseDto.ToolTrace> trace() {
        synchronized (trace) {
            return List.copyOf(trace);
        }
    }

    private boolean record(String tool, String summary) {
        iterations++;
        synchronized (trace) {
            trace.add(new TailorResponseDto.ToolTrace(tool, summary));
        }
        return iterations <= MAX_ITERATIONS;
    }

    @Tool(description = "Get the job title, truncated description and extracted keywords")
    public String get_job_description() {
        JobDto job = request == null ? null : request.job();
        if (!record("get_job_description", job == null ? "no job" : safe(job.title()))) {
            return "Tool limit reached.";
        }
        if (job == null) {
            return "No job in request.";
        }
        return "Title: " + safe(job.title()) + "\nDescription: " + truncate(safe(job.description()), 1800)
                + "\nKeywords: " + keywords.stream().limit(25).toList();
    }

    @Tool(description = "Get the PII-free candidate profile with original bullets")
    public String get_candidate_profile() {
        TailorProfileDto profile = request == null ? null : request.profile();
        if (!record("get_candidate_profile", profile == null ? "no profile" : safe(profile.fullName()))) {
            return "Tool limit reached.";
        }
        if (profile == null) {
            return "No profile in request.";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Name: ").append(safe(profile.fullName())).append("\nHeadline: ").append(safe(profile.headline()))
                .append("\nExperience months: ").append(profile.totalExperienceMonths())
                .append(" fresher=").append(profile.isFresher())
                .append("\nTarget titles: ").append(profile.targetTitles())
                .append("\nSkills: ").append(profile.skills());
        profile.workHistory().forEach(w -> sb.append("\nExperience: ").append(safe(w.title())).append(" at ")
                .append(safe(w.company())).append(" ").append(safe(w.startDate())).append("-").append(safe(w.endDate()))
                .append(" bullets=").append(w.bullets()));
        profile.projects().forEach(p -> sb.append("\nProject: ").append(safe(p.name()))
                .append(" tech=").append(p.techStack()).append(" summary=").append(safe(p.summary()))
                .append(" bullets=").append(p.bullets()));
        profile.education().forEach(e -> sb.append("\nEducation: ").append(safe(e.degree())).append(" ")
                .append(safe(e.institution())).append(" ").append(e.startYear()).append("-").append(e.endYear()));
        return truncate(sb.toString(), 3000);
    }

    @Tool(description = "Get the deterministic score breakdown with matched and missing skills")
    public String get_score_breakdown() {
        ScoreBreakdownDto breakdown = request == null ? null : request.scoreBreakdown();
        if (!record("get_score_breakdown", breakdown == null ? "no breakdown" : "score=" + breakdown.score())) {
            return "Tool limit reached.";
        }
        return breakdown == null ? "No score breakdown in request." : truncate(breakdown.toString(), 1200);
    }

    @Tool(description = "Find where in the original resume there is evidence for a keyword, or none")
    public String find_resume_evidence(@ToolParam(description = "keyword to look for") String keyword) {
        if (!record("find_resume_evidence", safe(keyword))) {
            return "Tool limit reached.";
        }
        TailorProfileDto profile = request == null ? null : request.profile();
        if (profile == null || keyword == null || keyword.isBlank()) {
            return "none";
        }
        List<String> hits = new ArrayList<>();
        profile.skills().forEach(s -> {
            if (matcher.contains(s.name() + " " + safe(s.evidence()), keyword)) {
                hits.add("skills:" + s.name());
            }
        });
        for (int i = 0; i < profile.workHistory().size(); i++) {
            var entry = profile.workHistory().get(i);
            for (int j = 0; j < entry.bullets().size(); j++) {
                if (matcher.contains(entry.bullets().get(j), keyword)) {
                    hits.add("experience[" + i + "].bullets[" + j + "]: " + truncate(entry.bullets().get(j), 120));
                }
            }
        }
        for (int i = 0; i < profile.projects().size(); i++) {
            var entry = profile.projects().get(i);
            String haystack = entry.name() + " " + safe(entry.summary()) + " " + entry.techStack() + " "
                    + entry.bullets();
            if (matcher.contains(haystack, keyword)) {
                hits.add("projects[" + i + "]: " + truncate(String.join(" ", entry.bullets()), 120));
            }
        }
        return hits.isEmpty() ? "none" : String.join("\n", hits);
    }

    @Tool(description = "Check keyword coverage of a draft tailored resume text")
    public String check_keyword_match(@ToolParam(description = "draft resume text") String draft) {
        TailorProfileDto profile = request == null ? null : request.profile();
        KeywordMatcher.Result result = matcher.match(draft, keywords, profile);
        if (!record("check_keyword_match", "ats=" + result.atsMatchPercent())) {
            return "Tool limit reached.";
        }
        return "atsMatchPercent=" + result.atsMatchPercent() + " covered="
                + result.covered().stream().limit(20).toList() + " addable="
                + result.addable().stream().limit(20).toList() + " notInProfile="
                + result.notInProfile().stream().limit(20).toList();
    }

    static String safe(String value) {
        return value == null ? "" : value;
    }

    static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
