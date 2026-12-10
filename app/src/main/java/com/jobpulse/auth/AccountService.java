package com.jobpulse.auth;

import com.jobpulse.common.OwnerResolver;
import com.jobpulse.resume.ProfileService;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Deletes the signed-in user's rows in one transaction. Cookies are cleared by the controller. */
@Service
public class AccountService {

    private final AppUserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final ProfileService profiles;
    private final OwnerResolver ownerResolver;

    public AccountService(AppUserRepository users, RefreshTokenRepository refreshTokens,
            ProfileService profiles, OwnerResolver ownerResolver) {
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.profiles = profiles;
        this.ownerResolver = ownerResolver;
    }

    @Transactional
    public void deleteCurrentUser() {
        UUID userId = ownerResolver.currentOwnerId();
        profiles.deleteAllForCurrentUser();
        refreshTokens.deleteByUserId(userId);
        users.deleteById(userId);
        // shortcut: saved-search tables arrive in A11; extend this transaction there.
    }
}
