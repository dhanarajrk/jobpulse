package com.jobpulse.resume;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Builds provider clients with a hard connect and read timeout. */
final class AiHttp {

    private AiHttp() {
    }

    static RestClient client(RestClient.Builder builder, String baseUrl, Duration timeout) {
        // 3s connect so a hung endpoint fails fast; read timeout stays the configured provider timeout.
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(3))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(timeout);
        return builder.clone().baseUrl(baseUrl).requestFactory(factory).build();
    }
}
