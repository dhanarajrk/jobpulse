package com.jobpulse.auth;

import com.jobpulse.common.InternalAuth;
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
        delete(resumeBaseUrl, "/internal/profiles", userId);
        delete(notificationBaseUrl, "/internal/saved-searches", userId);
        delete(jobAggregatorBaseUrl, "/internal/searches", userId);
    }

    private void delete(String baseUrl, String path, UUID userId) {
        RestClient client = InternalAuth.restClient(builder, baseUrl);
        InternalAuth.applyKey(client.delete().uri(path), internalKey, userId).retrieve().toBodilessEntity();
    }
}
