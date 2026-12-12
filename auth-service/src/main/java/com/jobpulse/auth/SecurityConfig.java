package com.jobpulse.auth;

import com.jobpulse.common.InternalCallFilter;
import com.jobpulse.common.ProblemResponses;
import com.jobpulse.common.RequestGuardFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.client.registration.ClientRegistration.ClientSettings;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * One filter chain for the monolith: Google OAuth2 login (authorization code + PKCE),
 * Bearer/cookie JWT authentication, and the public endpoints from the REST contract.
 * CSRF is disabled because cookies are SameSite and RequestGuardFilter enforces
 * X-Requested-By plus Origin on every state-changing request.
 */
@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(AuthProperties.class)
public class SecurityConfig {

    public static final String LOGIN_PATH = "/api/auth/login/google";
    public static final String CALLBACK_PATH = "/api/auth/callback/google";

    private final AuthProperties properties;
    private final TokenService tokenService;
    private final GoogleLoginSuccessHandler successHandler;
    private final String internalKey;

    public SecurityConfig(AuthProperties properties, TokenService tokenService,
            GoogleLoginSuccessHandler successHandler,
            @Value("${jobpulse.internal-key:${INTERNAL_API_KEY:}}") String internalKey) {
        this.properties = properties;
        this.tokenService = tokenService;
        this.successHandler = successHandler;
        this.internalKey = internalKey;
    }

    /** Google registration with PKCE required; static provider URIs, so startup never calls Google. */
    @Bean
    public ClientRegistrationRepository clientRegistrationRepository() {
        ClientRegistration google = ClientRegistration.withRegistrationId("google")
                .clientId(properties.googleClientId())
                .clientSecret(properties.googleClientSecret())
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri(redirectUri())
                .scope("openid", "email", "profile")
                .authorizationUri("https://accounts.google.com/o/oauth2/v2/auth")
                .tokenUri("https://oauth2.googleapis.com/token")
                .jwkSetUri("https://www.googleapis.com/oauth2/v3/certs")
                .issuerUri("https://accounts.google.com")
                .userInfoUri("https://openidconnect.googleapis.com/v1/userinfo")
                .userNameAttributeName("sub")
                .clientName("Google")
                .clientSettings(ClientSettings.builder().requireProofKey(true).build())
                .build();
        return new InMemoryClientRegistrationRepository(google);
    }

    // Behind Caddy/gateway the request URL is internal, so build the callback from the public base URL when configured.
    private String redirectUri() {
        String base = properties.appBaseUrl();
        return base == null || base.isBlank() ? "{baseUrl}" + CALLBACK_PATH : base + CALLBACK_PATH;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.GET, LOGIN_PATH, CALLBACK_PATH, "/dev/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/refresh", "/api/auth/logout").permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/prometheus", "/health", "/.well-known/jwks.json", "/error").permitAll()
                        // springdoc UI/API docs: internal-only (Caddy/gateway never route these paths, spec 22.1)
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                        .requestMatchers("/internal/**").hasAuthority("ROLE_INTERNAL")
                        .anyRequest().authenticated())
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(this::entryPoint)
                        .accessDeniedHandler(this::accessDenied))
                .oauth2Login(oauth2 -> oauth2
                        .clientRegistrationRepository(clientRegistrationRepository())
                        .authorizationEndpoint(endpoint -> endpoint.baseUri("/api/auth/login"))
                        .redirectionEndpoint(endpoint -> endpoint.baseUri(CALLBACK_PATH))
                        .successHandler(successHandler)
                        .failureHandler((request, response, exception) ->
                                response.sendRedirect(properties.appBaseUrl() + "/login?error=oauth")))
                .addFilterBefore(new JwtAuthenticationFilter(tokenService),
                        UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(new InternalCallFilter(internalKey), AuthorizationFilter.class)
                .addFilterBefore(new RequestGuardFilter(properties.appBaseUrl()), AuthorizationFilter.class);
        return http.build();
    }

    private CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(List.of(properties.appBaseUrl()));
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE"));
        configuration.setAllowedHeaders(List.of("Content-Type", "Authorization", "X-Requested-By"));
        configuration.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", configuration);
        return source;
    }

    private void entryPoint(HttpServletRequest request, HttpServletResponse response,
            org.springframework.security.core.AuthenticationException exception) throws IOException {
        if (isApi(request)) {
            ProblemResponses.write(response, 401, "Unauthorized", "A valid sign-in is required.");
        } else {
            response.sendRedirect(properties.appBaseUrl() + "/login");
        }
    }

    private void accessDenied(HttpServletRequest request, HttpServletResponse response,
            org.springframework.security.access.AccessDeniedException exception) throws IOException {
        if (isApi(request)) {
            ProblemResponses.write(response, 403, "Forbidden", "This request is not allowed.");
        } else {
            response.sendRedirect(properties.appBaseUrl() + "/login");
        }
    }

    private boolean isApi(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return uri.startsWith("/api/") || uri.startsWith("/actuator/") || uri.startsWith("/internal/");
    }
}
