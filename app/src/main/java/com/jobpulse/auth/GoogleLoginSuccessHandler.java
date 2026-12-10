package com.jobpulse.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

/**
 * Runs after Spring Security's OAuth2 login succeeds: upserts the user by google_sub,
 * starts a refresh-token family, sets both cookies and redirects to the app.
 * Logins with an unverified email are rejected.
 */
@Component
public class GoogleLoginSuccessHandler implements AuthenticationSuccessHandler {

    private final AppUserService userService;
    private final TokenService tokenService;
    private final AuthProperties properties;

    public GoogleLoginSuccessHandler(AppUserService userService, TokenService tokenService,
            AuthProperties properties) {
        this.userService = userService;
        this.tokenService = tokenService;
        this.properties = properties;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
            Authentication authentication) throws IOException {
        String subject = null;
        String email = null;
        String name = null;
        boolean emailVerified = false;
        if (authentication.getPrincipal() instanceof OidcUser oidcUser) {
            subject = oidcUser.getSubject();
            email = oidcUser.getClaimAsString("email");
            name = oidcUser.getClaimAsString("name");
            emailVerified = isTrue(oidcUser.getClaim("email_verified"));
        } else if (authentication.getPrincipal() instanceof OAuth2User oauth2User) {
            subject = oauth2User.getName();
            email = stringAttribute(oauth2User, "email");
            name = stringAttribute(oauth2User, "name");
            emailVerified = isTrue(oauth2User.getAttributes().get("email_verified"));
        }
        if (subject == null || email == null || !emailVerified) {
            response.sendRedirect(properties.appBaseUrl() + "/login?error=unverified-email");
            return;
        }
        AppUser user = userService.upsertGoogleUser(subject, email, name);
        tokenService.setTokenCookies(response, tokenService.startFamily(user));
        response.sendRedirect(properties.appBaseUrl());
    }

    private static String stringAttribute(OAuth2User user, String attribute) {
        Object value = user.getAttributes().get(attribute);
        return value == null ? null : value.toString();
    }

    private static boolean isTrue(Object value) {
        return Boolean.TRUE.equals(value) || "true".equals(value);
    }
}
