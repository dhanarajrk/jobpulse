package com.jobpulse.auth;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Creates or updates the user row for a Google subject. Never keyed by email. */
@Service
public class AppUserService {

    private final AppUserRepository users;

    public AppUserService(AppUserRepository users) {
        this.users = users;
    }

    @Transactional
    public AppUser upsertGoogleUser(String googleSub, String email, String name) {
        AppUser user = users.findByGoogleSub(googleSub)
                .orElseGet(() -> new AppUser(UUID.randomUUID(), googleSub, email, name));
        user.updateProfile(email, name);
        user.recordLogin(Instant.now());
        return users.save(user);
    }

    public Optional<AppUser> findById(UUID id) {
        return users.findById(id);
    }
}
