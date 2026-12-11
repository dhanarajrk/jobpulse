package com.jobpulse.jobs;

import com.jobpulse.common.InternalAuth;
import com.jobpulse.common.dto.JobDto;
import com.jobpulse.common.dto.ProfileDto;
import com.jobpulse.common.dto.RankRequest;
import com.jobpulse.common.dto.ScoredJobDto;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Calls matching-service to rank a batch; ownerId is captured on the request thread because batches run async. */
@Component
public class ScoringClient {

    private final RestClient client;
    private final String internalKey;

    public ScoringClient(RestClient.Builder builder,
            @Value("${jobpulse.matching-base-url:http://matching-service:8083}") String baseUrl,
            @Value("${jobpulse.internal-key:${INTERNAL_API_KEY:}}") String internalKey) {
        this.client = InternalAuth.restClient(builder, baseUrl);
        this.internalKey = internalKey;
    }

    public List<ScoredJobDto> rank(UUID ownerId, ProfileDto profile, List<Job> jobs, Instant now) {
        List<JobDto> dtos = jobs.stream().map(ScoringClient::toDto).toList();
        return client.post()
                .uri("/internal/scoring/rank")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .body(new RankRequest(profile, dtos, now))
                .headers(headers -> InternalAuth.applyKey(headers, internalKey, ownerId))
                .retrieve()
                .body(new ParameterizedTypeReference<List<ScoredJobDto>>() {
                });
    }

    static JobDto toDto(Job job) {
        return new JobDto(job.id(), job.source(), job.title(), job.company(), job.location(), job.country(),
                job.state(), job.city(), job.remote(), job.employmentType(), job.experienceHint(),
                job.description(), job.applyUrl(), job.postedAt(), job.fetchedAt(), job.skillsDetected());
    }
}
