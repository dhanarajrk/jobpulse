package com.jobpulse.jobs;

import com.jobpulse.common.skills.SkillMatcher;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Fans out to sources, then normalizes, filters and dedupes (spec 9.5). */
public class JobSearchService {

    private static final ExecutorService EXECUTOR = Executors.newVirtualThreadPerTaskExecutor();

    private final List<JobSource> sources;
    private final JobNormalizer normalizer;
    private final FreshnessFilter freshness = new FreshnessFilter();
    private final LocationFilter locationFilter = new LocationFilter();
    private final RelevanceFilter relevanceFilter = new RelevanceFilter();
    private final Duration sourceTimeout;
    private final SourceResultCache cache;

    public JobSearchService(List<JobSource> sources, SkillMatcher skillMatcher, LocationResolver locationResolver,
            Duration sourceTimeout) {
        this(sources, skillMatcher, locationResolver, sourceTimeout, null);
    }

    public JobSearchService(List<JobSource> sources, SkillMatcher skillMatcher, LocationResolver locationResolver,
            Duration sourceTimeout, SourceResultCache cache) {
        this.sources = List.copyOf(sources);
        this.normalizer = new JobNormalizer(skillMatcher, locationResolver);
        this.sourceTimeout = sourceTimeout == null ? Duration.ofSeconds(8) : sourceTimeout;
        this.cache = cache;
    }

    public List<Job> search(SearchRequest request) {
        Instant now = Instant.now();
        List<Job> jobs = new ArrayList<>();
        for (RawJob raw : fetchRaw(request)) {
            Job job = normalizer.normalize(raw, request.country());
            if (freshness.keep(job, now, request.maxAgeDays())) {
                jobs.add(job);
            }
        }
        return Dedupe.apply(jobs).stream()
                .filter(job -> locationFilter.keep(job, request))
                .filter(job -> relevanceFilter.keep(job, request))
                .toList();
    }

    private List<RawJob> fetchRaw(SearchRequest request) {
        List<CompletableFuture<List<RawJob>>> futures = new ArrayList<>();
        for (JobSource source : sources) {
            if (source.supports(request)) {
                futures.add(CompletableFuture.supplyAsync(() -> fetchCached(source, request), EXECUTOR));
            }
        }
        List<RawJob> all = new ArrayList<>();
        for (CompletableFuture<List<RawJob>> future : futures) {
            try {
                all.addAll(future.orTimeout(sourceTimeout.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS).join());
            } catch (CompletionException e) {
                // A failing or slow source must not fail the other sources.
            }
        }
        return all;
    }

    private List<RawJob> fetchCached(JobSource source, SearchRequest request) {
        if (cache == null) {
            return safeFetch(source, request);
        }
        // refresh skips the read but still stores the fresh result for later searches.
        List<RawJob> cached = request.refresh() ? null : cache.get(source.id(), request);
        if (cached != null) {
            return cached;
        }
        List<RawJob> jobs = safeFetch(source, request);
        cache.put(source.id(), request, jobs);
        return jobs;
    }

    private static List<RawJob> safeFetch(JobSource source, SearchRequest request) {
        try {
            List<RawJob> jobs = source.fetch(request);
            return jobs == null ? List.of() : jobs;
        } catch (Exception e) {
            return List.of();
        }
    }
}
