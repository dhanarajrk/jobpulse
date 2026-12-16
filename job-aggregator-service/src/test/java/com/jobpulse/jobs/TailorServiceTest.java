package com.jobpulse.jobs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.jobpulse.common.OwnerResolver;
import com.jobpulse.common.Scope;
import com.jobpulse.common.dto.FullProfileDto;
import com.jobpulse.common.dto.ScoredJobDto;
import com.jobpulse.common.dto.SkillDto;
import com.jobpulse.common.dto.TailorProfileDto;
import com.jobpulse.common.dto.TailorRequestDto;
import com.jobpulse.common.dto.TailorResponseDto;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Cache/regenerate/PUT-edit behaviour (spec 14): second identical call must not reach matching-service. */
class TailorServiceTest {

    static final class InMemoryTailorStore extends TailorStore {
        final Map<String, TailorResponseDto> cache = new HashMap<>();
        final Map<UUID, Stored> tailored = new HashMap<>();

        InMemoryTailorStore() {
            super(null);
        }

        @Override
        public Optional<TailorResponseDto> findCache(String key) {
            return Optional.ofNullable(cache.get(key));
        }

        @Override
        public void saveCache(String key, TailorResponseDto response) {
            cache.put(key, response);
        }

        @Override
        public Optional<Stored> findTailored(UUID id) {
            return Optional.ofNullable(tailored.get(id));
        }

        @Override
        public void saveTailored(Stored stored) {
            tailored.put(UUID.fromString(stored.response().tailorId()), stored);
        }
    }

    private final UUID owner = UUID.randomUUID();
    private final UUID searchId = UUID.randomUUID();
    private final UUID tailorId = UUID.randomUUID();
    private final TailorProfileDto profile = new TailorProfileDto("Test User", "Java Developer", 24, false,
            List.of("Java Developer"),
            List.of(new SkillDto("Java", "language", "advanced", "Built Java APIs")),
            List.of(), List.of(),
            List.of(new TailorProfileDto.WorkHistory("Software Engineer", "Acme", "2022-01", "2024-01", 24,
                    List.of("Built Java API serving 5000 users"))),
            "IN", "Karnataka", List.of("Bengaluru"), List.of("Java"));

    static TailorResponseDto response(UUID id) {
        return new TailorResponseDto(id.toString(), 6.0, "APPLY_WITH_CHANGES", List.of(), List.of(), 100,
                new TailorResponseDto.Keywords(List.of("Java"), List.of(), List.of()),
                new TailorResponseDto.Resume("Java Developer | Java", "Summary",
                        List.of(new TailorResponseDto.SkillGroup("Language", List.of("Java"))),
                        List.of(new TailorResponseDto.Experience("Software Engineer", "Acme", "2022-01", "2024-01",
                                List.of("Built Java API serving 5000 users"))),
                        List.of(), List.of()),
                List.of(), List.of(), "deterministic_fallback");
    }

    private ScoredJobDto scoredJob() {
        return new ScoredJobDto("job-1", "greenhouse", "Java Developer", "Acme", "Bengaluru", "IN", "Karnataka",
                "Bengaluru", false, "full-time", "2 years", "x".repeat(7000), "https://example.com",
                Instant.now(), Instant.now(), List.of("Java"), 60, List.of("Java"), List.of("Kubernetes"), List.of());
    }

    private SearchState state() {
        return new SearchState(searchId, owner, UUID.randomUUID(), SearchState.DONE, Instant.now(), 10, "IN",
                "Karnataka", List.of("Bengaluru"), Scope.COUNTRY.name().toLowerCase(), 7, false, false, false,
                false, "Java", List.of(scoredJob()));
    }

    @Test
    void firstCallHitsMatchingSecondHitsCacheRegenerateForces() throws Exception {
        SearchService searches = mock(SearchService.class);
        when(searches.ownedState(searchId)).thenReturn(state());
        ProfileClient profiles = mock(ProfileClient.class);
        when(profiles.fetchLlm(any())).thenReturn(profile);
        TailorClient client = mock(TailorClient.class);
        when(client.tailor(eq(owner), any())).thenReturn(response(tailorId));
        OwnerResolver resolver = mock(OwnerResolver.class);
        when(resolver.currentOwnerId()).thenReturn(owner);
        ObjectMapper mapper = JsonMapper.builder()
                .addModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule()).build();
        TailorService service = new TailorService(searches, profiles, client, new InMemoryTailorStore(), resolver,
                mapper);

        var first = service.tailor(searchId, "job-1", false);
        assertEquals(tailorId.toString(), first.tailorId());

        ArgumentCaptor<TailorRequestDto> captor = ArgumentCaptor.forClass(TailorRequestDto.class);
        verify(client, times(1)).tailor(eq(owner), captor.capture());
        assertEquals(6000, captor.getValue().job().description().length());
        String sent = mapper.writeValueAsString(captor.getValue());
        assertFalse(sent.contains("contact"), sent);
        assertFalse(sent.contains("@"), sent);

        service.tailor(searchId, "job-1", false);
        verify(client, times(1)).tailor(eq(owner), any());

        service.tailor(searchId, "job-1", true);
        verify(client, times(2)).tailor(eq(owner), any());
    }

    @Test
    void putStoresUserEditsVerbatimAndOtherOwnerGets404() {
        SearchService searches = mock(SearchService.class);
        when(searches.ownedState(searchId)).thenReturn(state());
        ProfileClient profiles = mock(ProfileClient.class);
        when(profiles.fetchLlm(any())).thenReturn(profile);
        TailorClient client = mock(TailorClient.class);
        when(client.tailor(eq(owner), any())).thenReturn(response(tailorId));
        OwnerResolver resolver = mock(OwnerResolver.class);
        when(resolver.currentOwnerId()).thenReturn(owner);
        TailorService service = new TailorService(searches, profiles, client, new InMemoryTailorStore(), resolver,
                JsonMapper.builder().addModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule()).build());
        service.tailor(searchId, "job-1", false);

        var editedResume = new TailorResponseDto.Resume("My custom headline", "My summary",
                List.of(new TailorResponseDto.SkillGroup("Language", List.of("InventedSkill"))),
                List.of(new TailorResponseDto.Experience("Software Engineer", "Acme", "2022-01", "2024-01",
                        List.of("Served 999999 users with FakeSkill"))),
                List.of(), List.of());
        var updated = service.edit(tailorId, response(tailorId).withResume(editedResume));
        assertEquals(editedResume, updated.resume(), "user edits are stored verbatim: no honesty filter on PUT");

        when(resolver.currentOwnerId()).thenReturn(UUID.randomUUID());
        assertThrows(TailorNotFoundException.class, () -> service.edit(tailorId, response(tailorId)));
        assertThrows(TailorNotFoundException.class, () -> service.edit(UUID.randomUUID(), response(tailorId)));
        assertThrows(TailorNotFoundException.class, () -> service.tailor(searchId, "missing-job", false));
        assertTrue(true);
    }
}
