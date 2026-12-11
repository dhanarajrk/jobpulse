package com.jobpulse.notify;

import com.jobpulse.common.InternalAuth;
import com.jobpulse.common.ResilientCall;
import com.jobpulse.common.dto.UserDto;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/** Looks up the digest recipient address from auth-service over /internal/**. */
@Component
public class UserClient {

    private final RestClient client;
    private final String internalKey;
    private final ResilientCall resilient = new ResilientCall();

    public UserClient(RestClient.Builder builder,
            @Value("${jobpulse.auth-base-url:http://auth-service:8085}") String baseUrl,
            @Value("${jobpulse.internal-key:${INTERNAL_API_KEY:}}") String internalKey) {
        this.client = InternalAuth.restClient(builder, baseUrl);
        this.internalKey = internalKey;
    }

    /** @return the user's email, or null if auth-service no longer has the user */
    public String emailOf(UUID userId) {
        try {
            UserDto dto = resilient.call("auth-service", () -> client.get()
                    .uri("/internal/users/{id}", userId)
                    .accept(MediaType.APPLICATION_JSON)
                    .headers(headers -> InternalAuth.applyKey(headers, internalKey, userId))
                    .retrieve()
                    .body(UserDto.class));
            return dto == null ? null : dto.email();
        } catch (RestClientResponseException e) {
            if (e.getStatusCode() == HttpStatus.NOT_FOUND) {
                return null;
            }
            throw e;
        }
    }
}
