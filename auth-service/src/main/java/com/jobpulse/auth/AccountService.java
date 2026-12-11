package com.jobpulse.auth;

import com.jobpulse.common.OwnerResolver;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Deletes the signed-in user's rows. Cookies are cleared by the controller. */
@Service
public class AccountService {

    private final AppUserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final PurgeClient purges;
    private final OwnerResolver ownerResolver;

    public AccountService(AppUserRepository users, RefreshTokenRepository refreshTokens,
            PurgeClient purges, OwnerResolver ownerResolver) {
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.purges = purges;
        this.ownerResolver = ownerResolver;
    }

    @Transactional
    public void deleteCurrentUser() {
        UUID userId = ownerResolver.currentOwnerId();
        // shortcut: the remote purges run before the local delete and are idempotent DELETEs,
        // so retrying the whole request after a failure is safe. Replaced by a user.deleted
        // event in B3 (transactional outbox).
        purges.deleteAllForUser(userId);
        refreshTokens.deleteByUserId(userId);
        users.deleteById(userId);
    }
}
