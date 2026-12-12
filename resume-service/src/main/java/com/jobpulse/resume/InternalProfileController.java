package com.jobpulse.resume;

import com.jobpulse.common.dto.FullProfileDto;
import com.jobpulse.common.dto.ProfileDto;
import com.jobpulse.common.dto.SkillDto;
import com.jobpulse.common.dto.TailorProfileDto;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Internal only: other services get the slim ProfileDto, the PII-free llm view for tailoring, or the full view (name/contact) for rendering a download. */
@RestController
public class InternalProfileController {

    private final ProfileService profiles;

    public InternalProfileController(ProfileService profiles) {
        this.profiles = profiles;
    }

    @GetMapping("/internal/profiles/{id}")
    public Object find(@PathVariable UUID id, @RequestParam(required = false) String view) {
        Profile profile = profiles.find(id);
        if ("llm".equalsIgnoreCase(view)) {
            return toTailorDto(profile.llm());
        }
        return "full".equalsIgnoreCase(view) ? toFullDto(profile) : toDto(profile);
    }

    @DeleteMapping("/internal/profiles")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAll() {
        profiles.deleteAllForCurrentUser();
    }

    @ExceptionHandler(ProfileNotFoundException.class)
    ProblemDetail notFound(ProfileNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Profile not found.");
    }

    static ProfileDto toDto(Profile profile) {
        return new ProfileDto(profile.fullName(), profile.totalExperienceMonths(), profile.isFresher(),
                profile.targetTitles(),
                profile.skills().stream()
                        .map(skill -> new SkillDto(skill.name(), skill.category(), skill.level(), skill.evidence()))
                        .toList(),
                profile.country(), profile.state(), profile.preferredLocations(), profile.searchKeywords());
    }

    /** Name + country + contact for resume rendering (C2). Contact goes only to the user's own download, never to an AI provider. */
    static FullProfileDto toFullDto(Profile profile) {
        Contact contact = profile.contact();
        FullProfileDto.Contact dto = contact == null ? null
                : new FullProfileDto.Contact(contact.email(), contact.phone(), contact.location(),
                        contact.links().stream().map(link -> new FullProfileDto.Link(link.label(), link.url())).toList());
        return new FullProfileDto(profile.fullName(), profile.country(), dto);
    }

    static TailorProfileDto toTailorDto(Profile profile) {
        Profile llm = profile.llm();
        return new TailorProfileDto(llm.fullName(), llm.headline(), llm.totalExperienceMonths(), llm.isFresher(),
                llm.targetTitles(),
                llm.skills().stream()
                        .map(s -> new SkillDto(s.name(), s.category(), s.level(), s.evidence())).toList(),
                llm.education().stream()
                        .map(e -> new TailorProfileDto.Education(e.degree(), e.institution(), e.startYear(), e.endYear()))
                        .toList(),
                llm.projects().stream()
                        .map(p -> new TailorProfileDto.ProjectEntry(p.name(), p.techStack(), p.summary(), p.bullets()))
                        .toList(),
                llm.workHistory().stream()
                        .map(w -> new TailorProfileDto.WorkHistory(w.title(), w.company(), w.startDate(), w.endDate(),
                                w.months(), w.bullets()))
                        .toList(),
                llm.country(), llm.state(), llm.preferredLocations(), llm.searchKeywords());
    }
}
