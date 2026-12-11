package com.jobpulse.common;

import com.jobpulse.common.OwnerResolver;
import java.util.UUID;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** The current owner is the JWT subject of the validated access token. Nothing else is trusted. */
@Component
public class JwtOwnerResolver implements OwnerResolver {

    @Override
    public UUID currentOwnerId() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken) {
            throw new IllegalStateException("No signed-in user on this request.");
        }
        try {
            return UUID.fromString(authentication.getName());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("The token subject is not a user id.", e);
        }
    }
}
