package com.jobpulse.jobs;

import com.jobpulse.common.InternalAuth;
import com.jobpulse.common.OwnerResolver;
import com.jobpulse.common.ResilientCall;
import com.jobpulse.common.dto.FullProfileDto;
import com.jobpulse.common.dto.ProfileDto;
import com.jobpulse.common.dto.TailorProfileDto;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Fetches a saved profile from resume-service GET /internal/profiles/{id} (spec B2): forwards the
 * user's Bearer token and carries the internal key with X-On-Behalf-Of, so resume-service rejects
 * a missing/wrong key and its ownership check 404s another user's profile.
 */
@Component
public class ProfileClient {

    private final RestClient client;
    private final String internalKey;
    private final OwnerResolver ownerResolver;
    private final ResilientCall resilient = new ResilientCall();

    public ProfileClient(RestClient.Builder builder,
            @Value("${jobpulse.resume-base-url:http://resume-service:8081}") String baseUrl,
            @Value("${jobpulse.internal-key:${INTERNAL_API_KEY:}}") String internalKey,
            OwnerResolver ownerResolver) {
        this.client = InternalAuth.restClient(builder, baseUrl);
        this.internalKey = internalKey;
        this.ownerResolver = ownerResolver;
    }

    public ProfileDto fetch(UUID profileId) {
        UUID ownerId = ownerResolver.currentOwnerId();
        try {
            return resilient.call("resume-service", () -> client.get()
                    .uri("/internal/profiles/{id}", profileId)
                    .header("Authorization", currentBearer())
                    .headers(headers -> InternalAuth.applyKey(headers, internalKey, ownerId))
                    .retrieve()
                    .body(ProfileDto.class));
        } catch (RestClientResponseException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                throw new ProfileNotFoundException(profileId);
            }
            throw e;
        }
    }

    /** PII-free llm projection for tailoring (spec 14.5): same auth/internal-key headers as fetch. */
    public TailorProfileDto fetchLlm(UUID profileId) {
        UUID ownerId = ownerResolver.currentOwnerId();
        try {
            return resilient.call("resume-service", () -> client.get()
                    .uri("/internal/profiles/{id}?view=llm", profileId)
                    .header("Authorization", currentBearer())
                    .headers(headers -> InternalAuth.applyKey(headers, internalKey, ownerId))
                    .retrieve()
                    .body(TailorProfileDto.class));
        } catch (RestClientResponseException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                throw new ProfileNotFoundException(profileId);
            }
            throw e;
        }
    }

    /** Full projection (name/contact) for rendering a download (C2): same auth/internal-key headers as fetch. */
    public FullProfileDto fetchFull(UUID profileId) {
        UUID ownerId = ownerResolver.currentOwnerId();
        try {
            return resilient.call("resume-service", () -> client.get()
                    .uri("/internal/profiles/{id}?view=full", profileId)
                    .header("Authorization", currentBearer())
                    .headers(headers -> InternalAuth.applyKey(headers, internalKey, ownerId))
                    .retrieve()
                    .body(FullProfileDto.class));
        } catch (RestClientResponseException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                throw new ProfileNotFoundException(profileId);
            }
            throw e;
        }
    }

    private static String currentBearer() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            String header = attrs.getRequest().getHeader("Authorization");
            if (header != null) {
                return header;
            }
        }
        return "";
    }
}
