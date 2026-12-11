package com.jobpulse.resume;

import com.jobpulse.common.dto.ProfileDto;
import com.jobpulse.common.dto.SkillDto;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Internal only: other services get the slim ProfileDto; contact details never leave this service. */
@RestController
public class InternalProfileController {

    private final ProfileService profiles;

    public InternalProfileController(ProfileService profiles) {
        this.profiles = profiles;
    }

    @GetMapping("/internal/profiles/{id}")
    public ProfileDto find(@PathVariable UUID id) {
        return toDto(profiles.find(id));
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
}
