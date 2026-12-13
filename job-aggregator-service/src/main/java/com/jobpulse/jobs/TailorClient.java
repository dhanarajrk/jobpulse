package com.jobpulse.jobs;

import com.jobpulse.common.InternalAuth;
import com.jobpulse.common.ResilientCall;
import com.jobpulse.common.dto.TailorRequestDto;
import com.jobpulse.common.dto.TailorResponseDto;
import java.time.Duration;
import java.util.Objects;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Calls matching-service POST /internal/tailor (spec 14.5). Matching itself returns the deterministic fallback when AI is unavailable. */
@Component
public class TailorClient {

    private final RestClient client;
    private final String internalKey;
    private final ResilientCall resilient = new ResilientCall();

    public TailorClient(RestClient.Builder builder,
            @Value("${jobpulse.matching-base-url:http://matching-service:8083}") String baseUrl,
            @Value("${jobpulse.internal-key:${INTERNAL_API_KEY:}}") String internalKey) {
        // 45 s read: the matching agent budget is 30 s (pairs with ResilientCall 'matching-tailor' 45 s / no retry).
        this.client = InternalAuth.restClient(builder, baseUrl, Duration.ofSeconds(45));
        this.internalKey = internalKey;
    }

    public TailorResponseDto tailor(UUID ownerId, TailorRequestDto request) {
        TailorResponseDto response = resilient.call("matching-tailor", () -> client.post()
                .uri("/internal/tailor")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .headers(headers -> InternalAuth.applyKey(headers, internalKey, ownerId))
                .retrieve()
                .body(TailorResponseDto.class));
        return Objects.requireNonNull(response, "matching-service returned no tailored resume");
    }
}
