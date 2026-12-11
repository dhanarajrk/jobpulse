package com.jobpulse.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

class GoogleLoginSuccessHandlerTest {

    private final AppUserService userService = mock(AppUserService.class);
    private final TokenService tokenService = mock(TokenService.class);
    private final AuthProperties properties = new AuthProperties("jobpulse", "job-finder",
            "http://localhost:5173", "", "", "", "id", "secret");
    private final GoogleLoginSuccessHandler handler =
            new GoogleLoginSuccessHandler(userService, tokenService, properties);
    private final AppUser user = new AppUser(UUID.randomUUID(), "sub-1", "a@example.com", "A");

    @BeforeEach
    void setUp() {
        when(userService.upsertGoogleUser("sub-1", "a@example.com", "A")).thenReturn(user);
        when(tokenService.startFamily(user))
                .thenReturn(new TokenService.IssuedTokens("access", "refresh"));
    }

    @Test
    void verifiedEmailUpsertsUserSetsCookiesAndRedirectsToApp() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        handler.onAuthenticationSuccess(null, response, authentication(true));

        verify(userService).upsertGoogleUser("sub-1", "a@example.com", "A");
        verify(tokenService).setTokenCookies(response, new TokenService.IssuedTokens("access", "refresh"));
        assertThat(response.getRedirectedUrl()).isEqualTo("http://localhost:5173");
    }

    @Test
    void unverifiedEmailIsRejectedWithoutCreatingAUser() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        handler.onAuthenticationSuccess(null, response, authentication(false));

        verifyNoInteractions(userService, tokenService);
        assertThat(response.getRedirectedUrl())
                .isEqualTo("http://localhost:5173/login?error=unverified-email");
    }

    @Test
    void stringTrueEmailVerifiedIsAccepted() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        handler.onAuthenticationSuccess(null, response, authentication("true"));
        assertThat(response.getRedirectedUrl()).isEqualTo("http://localhost:5173");
    }

    @Test
    void recordsLoginMetricsByOutcome() throws Exception {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        GoogleLoginSuccessHandler metered =
                new GoogleLoginSuccessHandler(userService, tokenService, properties, registry);

        metered.onAuthenticationSuccess(null, new MockHttpServletResponse(), authentication(true));
        metered.onAuthenticationSuccess(null, new MockHttpServletResponse(), authentication(false));

        assertThat(registry.find("login_total").tags("outcome", "success").counter().count()).isEqualTo(1.0);
        assertThat(registry.find("login_total").tags("outcome", "failure").counter().count()).isEqualTo(1.0);
    }

    private Authentication authentication(Object emailVerified) {
        OidcUser oidcUser = mock(OidcUser.class);
        when(oidcUser.getSubject()).thenReturn("sub-1");
        when(oidcUser.getClaimAsString("email")).thenReturn("a@example.com");
        when(oidcUser.getClaimAsString("name")).thenReturn("A");
        when(oidcUser.getClaim("email_verified")).thenReturn(emailVerified);
        return new UsernamePasswordAuthenticationToken(oidcUser, null);
    }
}
