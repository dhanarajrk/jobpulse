package com.jobpulse.notify;

import com.jobpulse.common.InternalAuth;
import com.jobpulse.common.ResilientCall;
import com.jobpulse.common.dto.InternalSearchRequest;
import com.jobpulse.common.dto.ScoredJobDto;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Asks job-aggregator-service to run one fresh 1-day search for a digest (spec 11/B1). */
@Component
public class JobSearchClient {

    private final RestClient client;
    private final String internalKey;
    private final ResilientCall resilient = new ResilientCall();

    public JobSearchClient(RestClient.Builder builder,
            @Value("${jobpulse.job-aggregator-base-url:http://job-aggregator-service:8082}") String baseUrl,
            @Value("${jobpulse.internal-key:${INTERNAL_API_KEY:}}") String internalKey) {
        this.client = InternalAuth.restClient(builder, baseUrl);
        this.internalKey = internalKey;
    }

    public List<ScoredJobDto> run(UUID ownerId, InternalSearchRequest request) {
        return resilient.call("job-aggregator-service", () -> client.post()
                .uri("/internal/searches/run")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .headers(headers -> InternalAuth.applyKey(headers, internalKey, ownerId))
                .retrieve()
                .body(new ParameterizedTypeReference<List<ScoredJobDto>>() {
                }));
    }
}
