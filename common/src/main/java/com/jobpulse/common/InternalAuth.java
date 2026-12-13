package com.jobpulse.common;

import java.time.Duration;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Headers and client setup for service-to-service calls on /internal/** (spec 20.4). */
public final class InternalAuth {

    public static final String KEY_HEADER = "X-Internal-Key";
    public static final String ON_BEHALF_HEADER = "X-On-Behalf-Of";

    private InternalAuth() {
    }

    /**
     * A RestClient with an 8 s timeout (spec 15) that propagates the correlation id from MDC,
     * generating one when the caller has none (background/digest threads).
     */
    public static RestClient restClient(RestClient.Builder builder, String baseUrl) {
        return restClient(builder, baseUrl, Duration.ofSeconds(8));
    }

    /** Same as {@link #restClient(RestClient.Builder, String)} with a custom read timeout (e.g. the 30 s tailor agent). */
    public static RestClient restClient(RestClient.Builder builder, String baseUrl, Duration readTimeout) {
        return builder.baseUrl(baseUrl)
                .requestFactory(timeoutFactory(readTimeout))
                .requestInterceptor(propagateRequestId())
                .build();
    }

    /** Connect 2 s / read 8 s: no outbound call may hang a request thread (spec 15). */
    public static SimpleClientHttpRequestFactory timeoutFactory() {
        return timeoutFactory(Duration.ofSeconds(8));
    }

    /** Connect 2 s with the given read timeout: no outbound call may hang a request thread (spec 15). */
    public static SimpleClientHttpRequestFactory timeoutFactory(Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(readTimeout);
        return factory;
    }

    private static ClientHttpRequestInterceptor propagateRequestId() {
        return (request, body, execution) -> {
            if (!request.getHeaders().containsKey(CorrelationFilter.REQUEST_ID_HEADER)) {
                String requestId = MDC.get("requestId");
                request.getHeaders().set(CorrelationFilter.REQUEST_ID_HEADER,
                        requestId == null || requestId.isBlank() ? UUID.randomUUID().toString() : requestId);
            }
            return execution.execute(request, body);
        };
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
