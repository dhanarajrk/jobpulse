package com.jobpulse.jobs;

import com.jobpulse.common.InternalAuth;
import com.jobpulse.common.ResilientCall;
import com.jobpulse.common.dto.JobDto;
import com.jobpulse.common.dto.ProfileDto;
import com.jobpulse.common.dto.RankRequest;
import com.jobpulse.common.dto.ScoredJobDto;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Calls matching-service POST /internal/score to rank a batch (spec B2). When matching-service is
 * down the jobs still reach the user: unscored, newest first, each flagged "ranking unavailable".
 * ownerId is captured on the request thread because batches run async.
 */
@Component
public class ScoringClient {

    private final RestClient client;
    private final String internalKey;
    private final ResilientCall resilient = new ResilientCall();

    public ScoringClient(RestClient.Builder builder,
            @Value("${jobpulse.matching-base-url:http://matching-service:8083}") String baseUrl,
            @Value("${jobpulse.internal-key:${INTERNAL_API_KEY:}}") String internalKey) {
        this.client = InternalAuth.restClient(builder, baseUrl);
        this.internalKey = internalKey;
    }

    public List<ScoredJobDto> rank(UUID ownerId, ProfileDto profile, List<Job> jobs, Instant now) {
        List<JobDto> dtos = jobs.stream().map(ScoringClient::toDto).toList();
        try {
            List<ScoredJobDto> scored = resilient.call("matching-service", () -> client.post()
                    .uri("/internal/score")
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                    .body(new RankRequest(profile, dtos, now))
                    .headers(headers -> InternalAuth.applyKey(headers, internalKey, ownerId))
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<ScoredJobDto>>() {
                    }));
            return scored == null ? unscored(jobs) : scored;
        } catch (RuntimeException e) {
            return unscored(jobs);
        }
    }

    /** Fallback order/tagging shared by every caller when ranking is unavailable (spec B2). */
    static List<ScoredJobDto> unscored(List<Job> jobs) {
        return jobs.stream()
                .sorted(Comparator.comparing(Job::postedAt,
                        Comparator.nullsLast(Comparator.<Instant>reverseOrder())))
                .map(job -> new ScoredJobDto(job.id(), job.source(), job.title(), job.company(), job.location(),
                        job.country(), job.state(), job.city(), job.remote(), job.employmentType(),
                        job.experienceHint(), job.description(), job.applyUrl(), job.postedAt(), job.fetchedAt(),
                        job.skillsDetected(), 0.0, List.of(), List.of(), List.of("ranking unavailable")))
                .toList();
    }

    static JobDto toDto(Job job) {
        return new JobDto(job.id(), job.source(), job.title(), job.company(), job.location(), job.country(),
                job.state(), job.city(), job.remote(), job.employmentType(), job.experienceHint(),
                job.description(), job.applyUrl(), job.postedAt(), job.fetchedAt(), job.skillsDetected());
    }
}
