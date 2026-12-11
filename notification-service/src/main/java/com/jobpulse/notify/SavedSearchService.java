package com.jobpulse.notify;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.OwnerResolver;
import com.jobpulse.common.dto.CreateSearchRequest;
import com.jobpulse.common.Scope;
import com.jobpulse.common.dto.ProfileDto;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SavedSearchService {

    public static final int MAX_PER_USER = 5;

    private final SavedSearchRepository searches;
    private final DigestLogRepository digestLogs;
    private final ProfileClient profiles;
    private final UserClient users;
    private final OwnerResolver ownerResolver;
    private final ObjectMapper mapper;

    public SavedSearchService(SavedSearchRepository searches, DigestLogRepository digestLogs,
            ProfileClient profiles, UserClient users, OwnerResolver ownerResolver, ObjectMapper mapper) {
        this.searches = searches;
        this.digestLogs = digestLogs;
        this.profiles = profiles;
        this.users = users;
        this.ownerResolver = ownerResolver;
        this.mapper = mapper;
    }

    public SavedSearchView create(CreateSavedSearchRequest req) {
        if (req.name() == null || req.name().isBlank()) {
            throw new SavedSearchValidationException("Saved search name is required.");
        }
        if (req.profileId() == null) {
            throw new SavedSearchValidationException("profileId is required.");
        }
        if (req.maxAgeDays() != null && !List.of(1, 3, 7, 14).contains(req.maxAgeDays())) {
            throw new SavedSearchValidationException("maxAgeDays must be one of 1, 3, 7, 14.");
        }
        parseScope(req.scope());
        UUID owner = ownerResolver.currentOwnerId();
        if (searches.countByOwnerId(owner) >= MAX_PER_USER) {
            throw new SavedSearchValidationException("You can save at most " + MAX_PER_USER + " searches.");
        }
        // Snapshot is the slim ProfileDto: it never held contact details in the first place.
        ProfileDto profile = profiles.fetch(req.profileId());
        String ownerEmail = users.emailOf(owner);
        boolean digestEnabled = req.digestEnabled() == null || req.digestEnabled();
        SavedSearch search = new SavedSearch(UUID.randomUUID(), owner, ownerEmail, req.name().trim(),
                write(profile), write(new CreateSearchRequest(req.profileId(), req.maxAgeDays(), req.country(),
                        req.state(), req.locations(), req.scope(), req.remoteOk(), req.includeGlobalRemote(),
                        req.includeSeniorRoles(), false)),
                digestEnabled);
        return view(searches.save(search));
    }

    public List<SavedSearchView> listMine() {
        return searches.findByOwnerIdOrderByCreatedAtAsc(ownerResolver.currentOwnerId()).stream().map(this::view).toList();
    }

    public SavedSearchView updateMine(UUID id, UpdateSavedSearchRequest req) {
        SavedSearch search = owned(id);
        if (req.name() != null) {
            if (req.name().isBlank()) {
                throw new SavedSearchValidationException("Saved search name must not be blank.");
            }
            search.rename(req.name().trim());
        }
        if (req.digestEnabled() != null) {
            search.setDigestEnabled(req.digestEnabled());
        }
        return view(searches.save(search));
    }

    @Transactional
    public void deleteMine(UUID id) {
        SavedSearch search = owned(id);
        digestLogs.deleteBySavedSearchId(search.getId());
        searches.delete(search);
    }

    @Transactional
    public void deleteAllForCurrentUser() {
        deleteAllForUser(ownerResolver.currentOwnerId());
    }

    /** Purge triggered by the user.deleted event; owner comes from the event, not a request. */
    @Transactional
    public void deleteAllForUser(UUID owner) {
        for (SavedSearch search : searches.findByOwnerIdOrderByCreatedAtAsc(owner)) {
            digestLogs.deleteBySavedSearchId(search.getId());
        }
        searches.deleteByOwnerId(owner);
    }

    /** One-click unsubscribe lands here: no login, the signed token is the capability. */
    @Transactional
    public void disableById(UUID id) {
        SavedSearch search = searches.findById(id).orElseThrow(() -> new SavedSearchNotFoundException(id));
        search.setDigestEnabled(false);
        searches.save(search);
    }

    public SavedSearch owned(UUID id) {
        SavedSearch search = searches.findById(id).orElseThrow(() -> new SavedSearchNotFoundException(id));
        if (!search.getOwnerId().equals(ownerResolver.currentOwnerId())) {
            throw new SavedSearchNotFoundException(id);
        }
        return search;
    }

    static Scope parseScope(String scope) {
        if (scope == null || scope.isBlank()) {
            return Scope.COUNTRY;
        }
        try {
            return Scope.valueOf(scope.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new SavedSearchValidationException("scope must be city, state or country.");
        }
    }

    private String write(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize saved search", e);
        }
    }

    private SavedSearchView view(SavedSearch search) {
        return new SavedSearchView(search.getId(), search.getName(), search.isDigestEnabled(),
                search.getLastRunAt(), search.getCreatedAt());
    }

    public record SavedSearchView(UUID id, String name, boolean digestEnabled, Instant lastRunAt, Instant createdAt) {
    }
}
