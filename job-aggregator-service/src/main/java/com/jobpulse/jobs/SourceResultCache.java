package com.jobpulse.jobs;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;

/** Caches raw source results for 24 hours (fresh enough for daily searches, cheap on API quota). */
public class SourceResultCache {

    private static final Duration TTL = Duration.ofHours(24);
    private static final TypeReference<List<RawJob>> RAW_JOBS = new TypeReference<>() {
    };

    private final StringRedisTemplate redis;
    private final JsonMapper mapper = JsonMapper.builder().addModule(new JavaTimeModule()).build();

    public SourceResultCache(StringRedisTemplate redis) {
        this.redis = redis;
    }

    /** Returns null on a miss or any cache failure, so the caller fetches live. */
    public List<RawJob> get(String source, SearchRequest request) {
        try {
            String json = redis.opsForValue().get(key(source, request));
            return json == null ? null : mapper.readValue(json, RAW_JOBS);
        } catch (Exception e) {
            return null;
        }
    }

    public void put(String source, SearchRequest request, List<RawJob> jobs) {
        try {
            redis.opsForValue().set(key(source, request), mapper.writeValueAsString(truncated(jobs)), TTL);
        } catch (Exception e) {
            // A cache failure must not fail the search.
        }
    }

    // Cached copies keep a bounded payload: full board descriptions (multi-MB across 800+ jobs)
    // serialize slowly enough on a small container to starve live fetches. UI snippets need far less.
    private static List<RawJob> truncated(List<RawJob> jobs) {
        return jobs.stream().map(job -> job.description() != null && job.description().length() > 4000
                ? new RawJob(job.source(), job.sourceJobId(), job.title(), job.company(), job.location(),
                        job.remote(), job.postedAt(), job.applyUrl(),
                        job.description().substring(0, 4000), job.employmentType(), job.experienceHint())
                : job).toList();
    }

    static String key(String source, SearchRequest request) {
        return "jobs:" + source + ":" + queryHash(request);
    }

    private static String queryHash(SearchRequest request) {
        String value = request.country() + "|" + request.scope() + "|" + request.state() + "|"
                + request.locations() + "|" + request.maxAgeDays() + "|" + request.includeGlobalRemote()
                + "|" + request.includeSeniorRoles() + "|" + request.targetTitles() + "|"
                + request.requiredSkills() + "|" + request.totalExperienceMonths() + "|" + request.isFresher();
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
