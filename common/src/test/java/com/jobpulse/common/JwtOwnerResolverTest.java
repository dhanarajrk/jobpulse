package com.jobpulse.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

class JwtOwnerResolverTest {

    private final JwtOwnerResolver resolver = new JwtOwnerResolver();

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void ownerIdIsTheTokenSubject() {
        UUID userId = UUID.randomUUID();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                userId.toString(), null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        assertThat(resolver.currentOwnerId()).isEqualTo(userId);
    }

    @Test
    void anonymousAndMissingAuthenticationAreRejected() {
        assertThatThrownBy(resolver::currentOwnerId).isInstanceOf(IllegalStateException.class);
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "anon", "anon", List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS"))));
        assertThatThrownBy(resolver::currentOwnerId).isInstanceOf(IllegalStateException.class);
    }
}
