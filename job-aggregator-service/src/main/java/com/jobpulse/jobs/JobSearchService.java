package com.jobpulse.jobs;

import com.jobpulse.common.Metrics;
import com.jobpulse.common.skills.SkillMatcher;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/** Fans out to sources, then normalizes, filters and dedupes (spec 9.5). */
public class JobSearchService {

    // Platform threads, deliberately not virtual: source fetches and cache IO do socket reads that
    // pin virtual carriers, and this container has 1 CPU (same reasoning as LeverSource.BOARDS).
    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool();

    private final List<JobSource> sources;
    private final JobNormalizer normalizer;
    private final FreshnessFilter freshness = new FreshnessFilter();
    private final LocationFilter locationFilter = new LocationFilter();
    private final RelevanceFilter relevanceFilter = new RelevanceFilter();
    private final Duration sourceTimeout;
    private final SourceResultCache cache;
    private final MeterRegistry meters;

    public JobSearchService(List<JobSource> sources, SkillMatcher skillMatcher, LocationResolver locationResolver,
            Duration sourceTimeout) {
        this(sources, skillMatcher, locationResolver, sourceTimeout, null, null);
    }

    public JobSearchService(List<JobSource> sources, SkillMatcher skillMatcher, LocationResolver locationResolver,
            Duration sourceTimeout, SourceResultCache cache) {
        this(sources, skillMatcher, locationResolver, sourceTimeout, cache, null);
    }

    public JobSearchService(List<JobSource> sources, SkillMatcher skillMatcher, LocationResolver locationResolver,
            Duration sourceTimeout, SourceResultCache cache, MeterRegistry meters) {
        this.sources = List.copyOf(sources);
        this.normalizer = new JobNormalizer(skillMatcher, locationResolver);
        this.sourceTimeout = sourceTimeout == null ? Duration.ofSeconds(8) : sourceTimeout;
        this.cache = cache;
        this.meters = meters;
    }

    public List<Job> search(SearchRequest request) {
        List<Job> jobs = Collections.synchronizedList(new ArrayList<>());
        searchStreaming(request, new SourceListener() {
            @Override
            public void started(String source) {
            }

            @Override
            public void jobs(String source, List<Job> batch) {
                jobs.addAll(batch);
            }

            @Override
            public void error(String source, String message) {
                // A failing source never fails the search (spec 9.1).
            }
        });
        return List.copyOf(jobs);
    }

    /**
     * shortcut: cross-source dedupe is first-batch-wins, so a later batch cannot replace an
     * earlier copy of the same job with a newer one. Upgrade if streaming dedupe matters.
     */
    public void searchStreaming(SearchRequest request, SourceListener listener) {
        Instant now = Instant.now();
        Set<String> seen = new HashSet<>();
        List<CompletableFuture<Void>> futures = new ArrayList<>();
        // Pre-search source selection: empty = all sources; excluded ones are skipped entirely
        // (no fetch, no quota spent, not even a status chip).
        Set<String> wanted = request.sources().stream()
                .map(value -> value.toLowerCase(java.util.Locale.ROOT))
                .collect(java.util.stream.Collectors.toSet());
        for (JobSource source : sources) {
            if (!wanted.isEmpty() && !wanted.contains(source.id())) {
                continue;
            }
            if (!source.supports(request)) {
                continue;
            }
            listener.started(source.id());
            CompletableFuture<Void> future = CompletableFuture
                    .supplyAsync(() -> fetchCached(source, request), EXECUTOR)
                    .orTimeout(sourceTimeout.toMillis(), TimeUnit.MILLISECONDS)
                    .handle((raw, error) -> {
                        if (error != null) {
                            Metrics.increment(meters, "source_errors_total", "source", source.id());
                            listener.error(source.id(), message(error));
                        } else {
                            List<Job> batch = process(raw, request, now, seen);
                            Metrics.incrementBy(meters, "jobs_fetched_total", batch.size(), "source", source.id());
                            listener.jobs(source.id(), batch);
                        }
                        return null;
                    });
            // Bound the handle stage too: slow process() must not block join() forever.
            future.orTimeout(sourceTimeout.toMillis(), TimeUnit.MILLISECONDS);
            futures.add(future);
        }
        for (CompletableFuture<Void> future : futures) {
            try {
                future.join();
            } catch (CompletionException ignored) {
                // Already reported as source_error by the handle callback.
            }
        }
    }

    private List<Job> process(List<RawJob> rawJobs, SearchRequest request, Instant now, Set<String> seen) {
        List<Job> jobs = new ArrayList<>();
        if (rawJobs != null) {
            for (RawJob raw : rawJobs) {
                Job job = normalizer.normalize(raw, request.country());
                if (freshness.keep(job, now, request.maxAgeDays())) {
                    jobs.add(job);
                }
            }
        }
        List<Job> deduped = Dedupe.apply(jobs).stream()
                .filter(job -> locationFilter.keep(job, request))
                .filter(job -> relevanceFilter.keep(job, request))
                .toList();
        synchronized (seen) {
            return deduped.stream().filter(job -> seen.add(Dedupe.key(job))).toList();
        }
    }

    private List<RawJob> fetchCached(JobSource source, SearchRequest request) {
        if (cache == null) {
            return fetch(source, request);
        }
        // refresh skips the read but still stores the fresh result for later searches.
        List<RawJob> cached = request.refresh() ? null : cache.get(source.id(), request);
        if (cached != null) {
            return cached;
        }
        List<RawJob> jobs = fetch(source, request);
        // Best-effort: a slow cache write must never hold up the search (observed 60s stalls
        // turning successful fetches into source timeouts). Fire and forget on a virtual thread.
        EXECUTOR.submit(() -> {
            cache.put(source.id(), request, jobs);
            return null;
        });
        return jobs;
    }

    private static List<RawJob> fetch(JobSource source, SearchRequest request) {
        List<RawJob> jobs = source.fetch(request);
        return jobs == null ? List.of() : jobs;
    }

    private static String message(Throwable error) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null
                ? error.getCause() : error;
        String detail = cause.getMessage();
        return detail == null || detail.isBlank()
                ? cause.getClass().getSimpleName() : detail;
    }
}
