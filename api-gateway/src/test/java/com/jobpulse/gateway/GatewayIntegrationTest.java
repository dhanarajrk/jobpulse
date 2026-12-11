package com.jobpulse.gateway;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlMatching;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.github.tomakehurst.wiremock.stubbing.ServeEvent;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.BodyInserters;

/**
 * B6: full gateway boot with a downstream stub (WireMock) and a test-issuer RSA key pair.
 * Covers routing, cookie-to-Bearer relay, spoofed internal-header stripping, 401/404 edge
 * behaviour, multipart upload routing, SSE pass-through, saved-search creation and account
 * deletion routing. Redis is absent on purpose: the rate-limit filter's in-memory fallback
 * must let traffic through. What happens inside each downstream service (AI-disabled resume
 * parsing, digest to MailHog) is covered by that service's own integration tests.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayIntegrationTest {

    private static final String SUBJECT = UUID.randomUUID().toString();
    private static final KeyPair KEY_PAIR = generateKeyPair();
    private static final Path PUBLIC_KEY_FILE = writePublicKey((RSAPublicKey) KEY_PAIR.getPublic());
    private static final WireMockServer STUB =
            new WireMockServer(WireMockConfiguration.options().dynamicPort());

    static {
        STUB.start();
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        String base = "http://localhost:" + STUB.port();
        registry.add("AUTH_SERVICE_URL", () -> base);
        registry.add("RESUME_SERVICE_URL", () -> base);
        registry.add("JOB_AGGREGATOR_SERVICE_URL", () -> base);
        registry.add("NOTIFICATION_SERVICE_URL", () -> base);
        registry.add("jobpulse.auth.public-key-path", PUBLIC_KEY_FILE::toString);
        // Nothing listens here: the rate-limit filter must fall back to its in-memory limiter.
        registry.add("spring.data.redis.port", () -> "6399");
    }

    @LocalServerPort
    private int port;

    @AfterAll
    static void stopStub() {
        STUB.stop();
    }

    @BeforeEach
    void setUp() {
        STUB.resetAll();
        STUB.stubFor(get(urlMatching("/api/profiles/.*")).willReturn(okJson("{\"id\":\"profile-1\"}")));
        STUB.stubFor(post(urlPathEqualTo("/api/resumes"))
                .willReturn(aResponse().withStatus(201).withHeader("Content-Type", "application/json")
                        .withBody("{\"profileId\":\"profile-1\"}")));
        STUB.stubFor(get(urlMatching("/api/searches/.*/stream"))
                .willReturn(aResponse().withStatus(200).withHeader("Content-Type", "text/event-stream")
                        .withBody("event: jobs\ndata: {\"source\":\"greenhouse\",\"jobs\":[]}\n\n")));
        STUB.stubFor(post(urlPathEqualTo("/api/saved-searches"))
                .willReturn(aResponse().withStatus(201).withHeader("Content-Type", "application/json")
                        .withBody("{\"id\":\"saved-1\"}")));
        STUB.stubFor(delete(urlPathEqualTo("/api/me")).willReturn(aResponse().withStatus(204)));
        STUB.stubFor(get(urlPathEqualTo("/dev/login"))
                .willReturn(aResponse().withStatus(302).withHeader("Location", "/")
                        .withHeader("Set-Cookie", "access_token=dev-token; HttpOnly; Path=/")));
    }

    private WebTestClient client() {
        return WebTestClient.bindToServer()
                .baseUrl("http://localhost:" + port)
                .responseTimeout(Duration.ofSeconds(15))
                .build();
    }

    private static KeyPair generateKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static Path writePublicKey(RSAPublicKey publicKey) {
        try {
            String pem = "-----BEGIN PUBLIC KEY-----\n"
                    + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(publicKey.getEncoded())
                    + "\n-----END PUBLIC KEY-----\n";
            Path file = Files.createTempFile("gateway-test-public-", ".pem");
            Files.writeString(file, pem);
            return file;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String token() {
        try {
            long now = System.currentTimeMillis();
            var claims = new JWTClaimsSet.Builder()
                    .issuer("jobpulse")
                    .audience("job-finder")
                    .subject(SUBJECT)
                    .issueTime(new Date(now))
                    .expirationTime(new Date(now + Duration.ofMinutes(5).toMillis()))
                    .build();
            var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).build(), claims);
            jwt.sign(new RSASSASigner((RSAPrivateKey) KEY_PAIR.getPrivate()));
            return jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static java.util.List<ServeEvent> servedRequests() {
        return STUB.getServeEvents().getRequests();
    }

    private WebTestClient.RequestHeadersSpec<?> withToken(WebTestClient.RequestHeadersSpec<?> spec) {
        return spec.cookie("access_token", token());
    }

    @Test
    void unauthenticatedRequestIs401AndDownstreamIsNotHit() {
        client().get().uri("/api/profiles/" + UUID.randomUUID())
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(servedRequests()).as("no request should reach the downstream stub").isEmpty();
    }

    @Test
    void invalidTokenIs401() {
        client().get().uri("/api/me").cookie("access_token", "not-a-real-jwt")
                .exchange().expectStatus().isUnauthorized();
    }

    @Test
    void cookieTokenIsRelayedAndSpoofedInternalHeadersStripped() {
        String jwt = token();
        client().get().uri("/api/profiles/" + UUID.randomUUID())
                .cookie("access_token", jwt)
                .header("X-Internal-Key", "evil-spoof")
                .header("X-On-Behalf-Of", UUID.randomUUID().toString())
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.id").isEqualTo("profile-1");

        var events = servedRequests().stream()
                .filter(e -> ("Bearer " + jwt).equals(e.getRequest().getHeader("Authorization")))
                .toList();
        assertThat(events).hasSize(1);
        assertThat(events.get(0).getRequest().containsHeader("X-Internal-Key")).isFalse();
        assertThat(events.get(0).getRequest().containsHeader("X-On-Behalf-Of")).isFalse();
    }

    @Test
    void devLoginRouteIsPublicAndPassesCookiesThrough() {
        client().get().uri("/dev/login")
                .exchange()
                .expectStatus().isEqualTo(HttpStatus.FOUND)
                .expectHeader().exists(HttpHeaders.SET_COOKIE);
    }

    @Test
    void internalPathIs404AtTheGateway() {
        client().get().uri("/internal/profiles/" + UUID.randomUUID())
                .cookie("access_token", token())
                .exchange().expectStatus().isNotFound();
        assertThat(servedRequests()).isEmpty();
    }

    @Test
    void resumeUploadRoutesToResumeService() {
        var builder = new MultipartBodyBuilder();
        builder.part("file", new ByteArrayResource("%PDF-1.4 test".getBytes()) {
            @Override
            public String getFilename() {
                return "resume.pdf";
            }
        }).contentType(MediaType.APPLICATION_PDF);

        withToken(client().post().uri("/api/resumes")
                        .header("X-Requested-By", "job-finder")
                        .contentType(MediaType.MULTIPART_FORM_DATA)
                        .body(BodyInserters.fromMultipartData(builder.build())))
                .exchange()
                .expectStatus().isCreated()
                .expectBody().jsonPath("$.profileId").isEqualTo("profile-1");
    }

    @Test
    void searchStreamPassesSseThrough() {
        var events = withToken(client().get().uri("/api/searches/" + UUID.randomUUID() + "/stream")
                        .accept(MediaType.TEXT_EVENT_STREAM))
                .exchange()
                .expectStatus().isOk()
                .returnResult(ServerSentEvent.class)
                .getResponseBody()
                .collectList()
                .block(Duration.ofSeconds(15));

        assertThat(events).hasSize(1);
        assertThat(events.get(0).event()).isEqualTo("jobs");
        assertThat(String.valueOf(events.get(0).data())).contains("greenhouse");
    }

    @Test
    void savedSearchCreateAndAccountDeletionRoute() {
        withToken(client().post().uri("/api/saved-searches")
                        .header("X-Requested-By", "job-finder")
                        .contentType(MediaType.APPLICATION_JSON)
                        .bodyValue("{\"name\":\"Java jobs\"}"))
                .exchange()
                .expectStatus().isCreated()
                .expectBody().jsonPath("$.id").isEqualTo("saved-1");

        withToken(client().delete().uri("/api/me")
                        .header("X-Requested-By", "job-finder"))
                .exchange()
                .expectStatus().isNoContent();
    }

    @Test
    void healthEndpointNeedsNoToken() {
        client().get().uri("/actuator/health/liveness")
                .exchange()
                .expectStatus().isOk();
    }
}
