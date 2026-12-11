package com.jobpulse.common;

import java.time.Duration;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Headers and client setup for service-to-service calls on /internal/** (spec 20.4). */
public final class InternalAuth {

    public static final String KEY_HEADER = "X-Internal-Key";
    public static final String ON_BEHALF_HEADER = "X-On-Behalf-Of";

    private InternalAuth() {
    }

    /** A RestClient with short timeouts: internal calls must never hang a request thread. */
    public static RestClient restClient(RestClient.Builder builder, String baseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(30));
        return builder.baseUrl(baseUrl).requestFactory(factory).build();
    }

    public static RestClient.RequestHeadersSpec<?> applyKey(RestClient.RequestHeadersSpec<?> spec,
            String internalKey, UUID onBehalfOf) {
        return spec.header(KEY_HEADER, internalKey == null ? "" : internalKey)
                .header(ON_BEHALF_HEADER, onBehalfOf == null ? "" : onBehalfOf.toString());
    }

    public static void applyKey(HttpHeaders headers, String internalKey, UUID onBehalfOf) {
        headers.set(KEY_HEADER, internalKey == null ? "" : internalKey);
        if (onBehalfOf != null) {
            headers.set(ON_BEHALF_HEADER, onBehalfOf.toString());
        }
    }
}
