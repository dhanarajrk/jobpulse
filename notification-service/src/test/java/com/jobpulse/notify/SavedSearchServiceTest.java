package com.jobpulse.notify;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.dto.ProfileDto;
import com.jobpulse.common.dto.SkillDto;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SavedSearchServiceTest {

    private final UUID owner = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private final UUID profileId = UUID.randomUUID();
    private final Map<UUID, SavedSearch> store = new HashMap<>();
    private SavedSearchRepository searches;
    private SavedSearchService service;

    private ProfileDto profile() {
        return new ProfileDto("Test User", 24, false, List.of("Java Developer"),
                List.of(new SkillDto("Java", "language", "advanced", "x")),
                "IN", "Maharashtra", List.of("Pune"), List.of());
    }

    private CreateSavedSearchRequest request(String name, Integer maxAge) {
        return new CreateSavedSearchRequest(name, profileId, maxAge, "IN", "Maharashtra",
                List.of("Pune"), "city", true, false, false, true);
    }

    @BeforeEach
    void setUp() {
        searches = mock(SavedSearchRepository.class);
        DigestLogRepository logs = mock(DigestLogRepository.class);
        ProfileClient profiles = mock(ProfileClient.class);
        when(profiles.fetch(profileId)).thenReturn(profile());
        UserClient users = mock(UserClient.class);
        when(users.emailOf(owner)).thenReturn("me@example.com");
        when(searches.save(any())).thenAnswer(inv -> {
            SavedSearch s = inv.getArgument(0);
            store.put(s.getId(), s);
            return s;
        });
        when(searches.findById(any())).thenAnswer(inv -> Optional.ofNullable(store.get(inv.getArgument(0))));
        when(searches.countByOwnerId(owner)).thenAnswer(inv -> store.values().stream()
                .filter(s -> s.getOwnerId().equals(owner)).count());
        service = new SavedSearchService(searches, logs, profiles, users, () -> owner, new ObjectMapper());
    }

    @Test
    void createStoresSnapshotWithoutContactDetails() {
        var view = service.create(request("Java jobs", 7));
        SavedSearch saved = store.get(view.id());
        assertEquals("me@example.com", saved.getOwnerEmail());
        assertFalse(saved.getProfileSnapshot().contains("me@example.com"));
        assertFalse(saved.getProfileSnapshot().contains("+91-9999999999"));
        assertTrue(view.digestEnabled());
    }

    @Test
    void createAllowsAtMostFivePerUser() {
        for (int i = 0; i < 5; i++) {
            service.create(request("Search " + i, 7));
        }
        assertThrows(SavedSearchValidationException.class, () -> service.create(request("Sixth", 7)));
    }

    @Test
    void createRejectsBlankNameAndBadMaxAge() {
        assertThrows(SavedSearchValidationException.class, () -> service.create(request(" ", 7)));
        assertThrows(SavedSearchValidationException.class, () -> service.create(request("Ok", 5)));
    }

    @Test
    void otherUsersSearchIsNotFound() {
        SavedSearch theirs = new SavedSearch(UUID.randomUUID(), other, "other@example.com", "Theirs",
                "{}", "{}", true);
        store.put(theirs.getId(), theirs);
        assertThrows(SavedSearchNotFoundException.class, () -> service.owned(theirs.getId()));
        assertThrows(SavedSearchNotFoundException.class,
                () -> service.updateMine(theirs.getId(), new UpdateSavedSearchRequest("Hijack", false)));
    }

    @Test
    void updateCanRenameAndPause() {
        var view = service.create(request("Old name", 7));
        var updated = service.updateMine(view.id(), new UpdateSavedSearchRequest("New name", false));
        assertEquals("New name", updated.name());
        assertFalse(updated.digestEnabled());
    }
}
