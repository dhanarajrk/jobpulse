package com.jobpulse.auth;

import com.jobpulse.common.OwnerResolver;
import com.jobpulse.notify.SavedSearchService;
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
    private final SavedSearchService savedSearches;
    private final OwnerResolver ownerResolver;

    public AccountService(AppUserRepository users, RefreshTokenRepository refreshTokens,
            ProfileService profiles, SavedSearchService savedSearches, OwnerResolver ownerResolver) {
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.profiles = profiles;
        this.savedSearches = savedSearches;
        this.ownerResolver = ownerResolver;
    }

    @Transactional
    public void deleteCurrentUser() {
        UUID userId = ownerResolver.currentOwnerId();
        profiles.deleteAllForCurrentUser();
        savedSearches.deleteAllForCurrentUser();
        refreshTokens.deleteByUserId(userId);
        users.deleteById(userId);
    }
}
