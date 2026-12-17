package com.jobpulse.jobs;

import com.jobpulse.common.OwnerResolver;
import com.jobpulse.common.Scope;
import com.jobpulse.common.dto.InternalSearchRequest;
import com.jobpulse.common.dto.ProfileDto;
import com.jobpulse.common.dto.ScoredJobDto;
import com.jobpulse.common.dto.SkillDto;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Internal only (spec 11/B1): notification-service's digest asks for one fresh 1-day search per saved
 * search. Runs the same fetch + deterministic ranking as a user search, synchronously.
 */
@RestController
public class InternalSearchController {

    private final JobSearchService jobSearchService;
    private final ScoringClient scoring;
    private final SearchService searches;
    private final OwnerResolver ownerResolver;

    public InternalSearchController(JobSearchService jobSearchService, ScoringClient scoring,
            SearchService searches, OwnerResolver ownerResolver) {
        this.jobSearchService = jobSearchService;
        this.scoring = scoring;
        this.searches = searches;
        this.ownerResolver = ownerResolver;
    }

    @PostMapping("/internal/searches/run")
    public List<ScoredJobDto> run(@RequestBody InternalSearchRequest request) {
        ProfileDto profile = request.profile();
        String country = firstNonBlank(request.country(), profile.country(), "IN").strip()
                .toUpperCase(Locale.ROOT);
        String state = firstNonBlank(request.state(), profile.state(), null);
        List<String> locations = (request.locations() == null || request.locations().isEmpty())
                ? profile.preferredLocations() : request.locations();
        Scope scope = SearchService.parseScope(request.scope());
        boolean global = Boolean.TRUE.equals(request.includeGlobalRemote());
        boolean senior = Boolean.TRUE.equals(request.includeSeniorRoles());
        List<String> requiredSkills = profile.skills().stream().map(SkillDto::name).toList();
        ProfileDto scoringProfile = SearchService.withSearchLocation(profile, country, state, locations,
                request.remoteOk());
        // Digests always look at the last day only (spec 12).
        // Adzuna is deliberately absent: its 25-request free quota is reserved for interactive
        // searches, and this unattended daily run must not drain it.
        SearchRequest searchRequest = new SearchRequest(country, scope, state, locations, 1, global, senior,
                profile.targetTitles(), requiredSkills, profile.totalExperienceMonths(), profile.isFresher(),
                false, List.of("greenhouse", "lever", "ashby", "jsearch"));
        List<Job> jobs = jobSearchService.search(searchRequest);
        return scoring.rank(ownerResolver.currentOwnerId(), scoringProfile, jobs, Instant.now());
    }

    @DeleteMapping("/internal/searches")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void purge() {
        searches.purgeForCurrentUser();
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }
}
