package com.jobpulse.notify;

import com.jobpulse.common.InternalAuth;
import com.jobpulse.common.dto.ProfileDto;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Fetches the caller's saved profile from resume-service, forwarding their Bearer token (spec 20.4). */
@Component
public class ProfileClient {

    private final RestClient client;

    public ProfileClient(RestClient.Builder builder,
            @Value("${jobpulse.resume-base-url:http://resume-service:8081}") String baseUrl) {
        this.client = InternalAuth.restClient(builder, baseUrl);
    }

    public ProfileDto fetch(UUID profileId) {
        try {
            return client.get()
                    .uri("/internal/profiles/{id}", profileId)
                    .header("Authorization", currentBearer())
                    .retrieve()
                    .body(ProfileDto.class);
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
