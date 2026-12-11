package com.jobpulse.auth;

import com.jobpulse.common.OwnerResolver;
import com.jobpulse.common.messaging.Messaging;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Deletes the signed-in user's rows. Cookies are cleared by the controller. */
@Service
public class AccountService {

    private final AppUserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final OutboxEventRepository outbox;
    private final OwnerResolver ownerResolver;

    public AccountService(AppUserRepository users, RefreshTokenRepository refreshTokens,
            OutboxEventRepository outbox, OwnerResolver ownerResolver) {
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.outbox = outbox;
        this.ownerResolver = ownerResolver;
    }

    @Transactional
    public void deleteCurrentUser() {
        UUID userId = ownerResolver.currentOwnerId();
        // Same transaction as the local deletes: either the user is gone and the event is
        // queued in the outbox, or neither happens. Other services purge on the event (B3).
        outbox.save(new OutboxEvent(UUID.randomUUID(), Messaging.USER_DELETED,
                "{\"userId\":\"" + userId + "\"}"));
        refreshTokens.deleteByUserId(userId);
        users.deleteById(userId);
    }
}
