package com.jobpulse.auth;

import com.jobpulse.common.InternalAuth;
import com.jobpulse.common.ResilientCall;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Tells the other services to delete this user's data before the local rows go (account deletion). */
@Component
public class PurgeClient {

    private final String resumeBaseUrl;
    private final String notificationBaseUrl;
    private final String jobAggregatorBaseUrl;
    private final String internalKey;
    private final RestClient.Builder builder;
    private final ResilientCall resilient = new ResilientCall();

    public PurgeClient(RestClient.Builder builder,
            @Value("${jobpulse.resume-base-url:http://resume-service:8081}") String resumeBaseUrl,
            @Value("${jobpulse.notification-base-url:http://notification-service:8084}") String notificationBaseUrl,
            @Value("${jobpulse.job-aggregator-base-url:http://job-aggregator-service:8082}") String jobAggregatorBaseUrl,
            @Value("${jobpulse.internal-key:${INTERNAL_API_KEY:}}") String internalKey) {
        this.builder = builder;
        this.resumeBaseUrl = resumeBaseUrl;
        this.notificationBaseUrl = notificationBaseUrl;
        this.jobAggregatorBaseUrl = jobAggregatorBaseUrl;
        this.internalKey = internalKey;
    }

    public void deleteAllForUser(UUID userId) {
        delete("resume-service", resumeBaseUrl, "/internal/profiles", userId);
        delete("notification-service", notificationBaseUrl, "/internal/saved-searches", userId);
        delete("job-aggregator-service", jobAggregatorBaseUrl, "/internal/searches", userId);
    }

    private void delete(String name, String baseUrl, String path, UUID userId) {
        resilient.call(name, () -> {
            RestClient client = InternalAuth.restClient(builder, baseUrl);
            InternalAuth.applyKey(client.delete().uri(path), internalKey, userId).retrieve().toBodilessEntity();
            return null;
        });
    }
}
