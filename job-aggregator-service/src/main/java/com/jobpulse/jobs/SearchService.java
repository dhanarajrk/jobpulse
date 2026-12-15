package com.jobpulse.jobs;

import com.jobpulse.common.Metrics;
import com.jobpulse.common.OwnerResolver;
import io.micrometer.core.instrument.MeterRegistry;
import com.jobpulse.common.Scope;
import com.jobpulse.common.dto.CreateSearchRequest;
import com.jobpulse.common.dto.ProfileDto;
import com.jobpulse.common.dto.ScoredJobDto;
import com.jobpulse.common.dto.SkillDto;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Starts searches from the saved profile (via resume-service), streams per-source batches, keeps state in Redis (spec 11). */
@Service
public class SearchService {

    private static final Set<Integer> ALLOWED_AGES = Set.of(0, 1, 3, 7, 14);
    private static final ExecutorService EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();

    public record BufferedEvent(String name, Object data) {
    }

    private static final class Run {
        volatile SearchState state;
        final List<BufferedEvent> events = new ArrayList<>();
        final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();
        boolean finished;
    }

    private final ProfileClient profiles;
    private final JobSearchService jobSearchService;
    private final ScoringClient scoring;
    private final SearchStateStore store;
    private final DeepLinks deepLinks;
    private final OwnerResolver ownerResolver;
    private final MeterRegistry meters;
    private final Map<UUID, Run> runs = new ConcurrentHashMap<>();

    public SearchService(ProfileClient profiles, JobSearchService jobSearchService, ScoringClient scoring,
            SearchStateStore store, DeepLinks deepLinks, OwnerResolver ownerResolver) {
        this(profiles, jobSearchService, scoring, store, deepLinks, ownerResolver, (MeterRegistry) null);
    }

    public SearchService(ProfileClient profiles, JobSearchService jobSearchService, ScoringClient scoring,
            SearchStateStore store, DeepLinks deepLinks, OwnerResolver ownerResolver, MeterRegistry meters) {
        this.profiles = profiles;
        this.jobSearchService = jobSearchService;
        this.scoring = scoring;
        this.store = store;
        this.deepLinks = deepLinks;
        this.ownerResolver = ownerResolver;
        this.meters = meters;
    }

    @Autowired
    public SearchService(ProfileClient profiles, JobSearchService jobSearchService, ScoringClient scoring,
            SearchStateStore store, DeepLinks deepLinks, OwnerResolver ownerResolver,
            ObjectProvider<MeterRegistry> meters) {
        this(profiles, jobSearchService, scoring, store, deepLinks, ownerResolver, meters.getIfAvailable());
    }

    public SearchState create(CreateSearchRequest request) {
        if (request == null || request.profileId() == null) {
            throw new SearchValidationException("profileId is required.");
        }
        int maxAgeDays = request.maxAgeDays() == null ? 7 : request.maxAgeDays();
        if (!ALLOWED_AGES.contains(maxAgeDays)) {
            throw new SearchValidationException("maxAgeDays must be one of 1, 3, 7 or 14.");
        }
        // Captured here: the async run thread has no SecurityContext / request to read the owner from.
        UUID ownerId = ownerResolver.currentOwnerId();
        Scope scope = parseScope(request.scope());
        // Always the profile saved on the server, i.e. the user's edited version (spec 11).
        ProfileDto profile = profiles.fetch(request.profileId());
        String country = firstNonBlank(request.country(), profile.country(), "IN").strip()
                .toUpperCase(Locale.ROOT);
        String state = firstNonBlank(request.state(), profile.state(), null);
        List<String> locations = request.locations() == null || request.locations().isEmpty()
                ? profile.preferredLocations() : request.locations();
        boolean remoteOk = Boolean.TRUE.equals(request.remoteOk());
        boolean global = Boolean.TRUE.equals(request.includeGlobalRemote());
        boolean senior = Boolean.TRUE.equals(request.includeSeniorRoles());
        boolean refresh = Boolean.TRUE.equals(request.refresh());
        List<String> sources = request.sources() == null ? List.of() : request.sources();

        List<String> requiredSkills = profile.skills().stream().map(SkillDto::name).toList();
        ProfileDto scoringProfile = withSearchLocation(profile, country, state, locations, request.remoteOk());
        SearchRequest searchRequest = new SearchRequest(country, scope, state, locations, maxAgeDays, global,
                senior, profile.targetTitles(), requiredSkills, profile.totalExperienceMonths(),
                profile.isFresher(), refresh, sources);

        SearchState initial = new SearchState(UUID.randomUUID(), ownerId,
                request.profileId(), SearchState.RUNNING, Instant.now(), 0, country, state, locations,
                scope.name().toLowerCase(Locale.ROOT), maxAgeDays, remoteOk, global, senior, refresh,
                keywords(profile), List.of(), sources);
        Run run = new Run();
        run.state = initial;
        runs.put(initial.searchId(), run);
        store.save(initial);
        String requestId = MDC.get("requestId");
        EXECUTOR.execute(() -> runSearch(run, ownerId, searchRequest, scoringProfile, requestId));
        return initial;
    }

    /** Deletes this user's in-flight runs and persisted states (account deletion purge). */
    public void purgeForCurrentUser() {
        purgeForUser(ownerResolver.currentOwnerId());
    }

    /** Purge triggered by the user.deleted event; owner comes from the event, not a request. */
    public void purgeForUser(UUID ownerId) {
        runs.values().removeIf(run -> ownerId.equals(run.state.ownerId()));
        store.deleteByOwner(ownerId);
        if (tailorStore != null) {
            tailorStore.deleteByOwner(ownerId);
        }
    }

    private volatile TailorStore tailorStore;

    @Autowired(required = false)
    void setTailorStore(TailorStore tailorStore) {
        this.tailorStore = tailorStore;
    }

    /** Owner-checked state for the tailor flow (same 404 rule as results/stream). */
    SearchState ownedState(UUID searchId) {
        return owned(searchId);
    }

    public SearchResults results(UUID searchId) {
        return SearchResults.from(owned(searchId));
    }

    public List<PortalLink> deeplinks(UUID searchId) {
        SearchState state = owned(searchId);
        return deepLinks.build(state.keywords(), linkLocation(state), state.maxAgeDays(), state.country());
    }

    public SseEmitter stream(UUID searchId) {
        owned(searchId);
        SseEmitter emitter = new SseEmitter(300_000L);
        Run run = runs.get(searchId);
        if (run == null) {
            replayFromState(emitter, owned(searchId));
            return emitter;
        }
        synchronized (run) {
            run.emitters.add(emitter);
            for (BufferedEvent event : run.events) {
                sendTo(run, emitter, event);
            }
            if (run.finished) {
                run.emitters.remove(emitter);
                emitter.complete();
            }
        }
        emitter.onCompletion(() -> run.emitters.remove(emitter));
        emitter.onTimeout(() -> run.emitters.remove(emitter));
        emitter.onError((e) -> run.emitters.remove(emitter));
        return emitter;
    }

    /** Events buffered for one search; lets tests assert SSE order without a servlet container. */
    List<BufferedEvent> events(UUID searchId) {
        owned(searchId);
        Run run = runs.get(searchId);
        if (run == null) {
            return List.of();
        }
        synchronized (run) {
            return List.copyOf(run.events);
        }
    }

    private void runSearch(Run run, UUID ownerId, SearchRequest request, ProfileDto scoringProfile, String requestId) {
        if (requestId != null) {
            MDC.put("requestId", requestId);
        }
        MDC.put("userId", ownerId.toString());
        try {
        Instant started = Instant.now();
        jobSearchService.searchStreaming(request, new SourceListener() {
            @Override
            public void started(String source) {
                emit(run, "source_started", Map.of("source", source));
            }

            @Override
            public void jobs(String source, List<Job> batch) {
                List<ScoredJobDto> views = scoring.rank(ownerId, scoringProfile, batch, Instant.now());
                synchronized (run) {
                    List<ScoredJobDto> merged = new ArrayList<>(run.state.jobs());
                    merged.addAll(views);
                    run.state = run.state.withJobs(merged);
                    store.save(run.state);
                }
                emit(run, "jobs", Map.of("source", source, "jobs", views));
            }

            @Override
            public void error(String source, String message) {
                emit(run, "source_error", Map.of("source", source, "message", message));
            }
        });
        long durationMs = Duration.between(started, Instant.now()).toMillis();
        Metrics.record(meters, "search_duration_seconds", Duration.ofMillis(durationMs));
        synchronized (run) {
            run.state = run.state.done(durationMs);
            store.save(run.state);
        }
        emit(run, "done", Map.of("totalJobs", run.state.jobs().size(), "durationMs", durationMs));
        synchronized (run) {
            run.finished = true;
            for (SseEmitter emitter : List.copyOf(run.emitters)) {
                emitter.complete();
            }
            run.emitters.clear();
        }
        } finally {
            MDC.remove("requestId");
            MDC.remove("userId");
        }
    }

    private void emit(Run run, String name, Object data) {
        BufferedEvent event = new BufferedEvent(name, data);
        synchronized (run) {
            run.events.add(event);
            for (SseEmitter emitter : run.emitters) {
                sendTo(run, emitter, event);
            }
        }
    }

    private void sendTo(Run run, SseEmitter emitter, BufferedEvent event) {
        try {
            emitter.send(SseEmitter.event().name(event.name()).data(event.data()));
        } catch (Exception e) {
            run.emitters.remove(emitter);
        }
    }

    private void replayFromState(SseEmitter emitter, SearchState state) {
        try {
            Map<String, List<ScoredJobDto>> bySource = new LinkedHashMap<>();
            for (ScoredJobDto job : state.jobs()) {
                bySource.computeIfAbsent(job.source(), key -> new ArrayList<>()).add(job);
            }
            bySource.forEach((source, jobs) -> sendQuietly(emitter, "jobs",
                    Map.of("source", source, "jobs", jobs)));
            if (SearchState.DONE.equals(state.status())) {
                sendQuietly(emitter, "done",
                        Map.of("totalJobs", state.jobs().size(), "durationMs", state.durationMs()));
                emitter.complete();
            }
        } catch (Exception ignored) {
            // Client went away.
        }
    }

    private static void sendQuietly(SseEmitter emitter, String name, Object data) {
        try {
            emitter.send(SseEmitter.event().name(name).data(data));
        } catch (Exception ignored) {
            // Client went away.
        }
    }

    private SearchState owned(UUID searchId) {
        Run run = runs.get(searchId);
        SearchState state = run != null ? run.state
                : store.find(searchId).orElseThrow(() -> new SearchNotFoundException(searchId));
        if (!state.ownerId().equals(ownerResolver.currentOwnerId())) {
            throw new SearchNotFoundException(searchId);
        }
        return state;
    }

    static Scope parseScope(String scope) {
        if (scope == null || scope.isBlank()) {
            return Scope.COUNTRY;
        }
        try {
            return Scope.valueOf(scope.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new SearchValidationException("scope must be city, state or country.");
        }
    }

    static ProfileDto withSearchLocation(ProfileDto profile, String country, String state,
            List<String> locations, Boolean remoteOk) {
        List<String> effective = new ArrayList<>(locations);
        boolean hasRemote = effective.stream().anyMatch(v -> v != null && v.equalsIgnoreCase("remote"));
        if (Boolean.TRUE.equals(remoteOk) && !hasRemote) {
            effective.add("Remote");
        } else if (Boolean.FALSE.equals(remoteOk)) {
            effective.removeIf(v -> v != null && v.equalsIgnoreCase("remote"));
        }
        return profile.withLocation(country, state, effective);
    }

    private static String keywords(ProfileDto profile) {
        String title = profile.targetTitles().stream().filter(v -> v != null && !v.isBlank())
                .findFirst().orElse("");
        String skill = profile.skills().stream().map(SkillDto::name)
                .filter(v -> v != null && !v.isBlank()).findFirst().orElse("");
        return (title + " " + skill).strip();
    }

    private static String linkLocation(SearchState state) {
        if ("city".equals(state.scope()) && !state.locations().isEmpty()) {
            return state.locations().get(0);
        }
        if (state.state() != null && !state.state().isBlank()) {
            return state.state();
        }
        return state.locations().isEmpty() ? state.country() : state.locations().get(0);
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }
}
