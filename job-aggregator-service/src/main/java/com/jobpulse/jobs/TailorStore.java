package com.jobpulse.jobs;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.jobpulse.common.dto.TailorResponseDto;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * Redis for tailored resumes (spec 14): result cache `tailor:{ownerId}:{profileVersionHash}:{jobId}` TTL 1h,
 * plus the stored tailored resume `tailored:{tailorId}` TTL 24h used by PUT edits/downloads.
 * Failures never fail the request; a miss just recomputes. Methods are non-final for in-memory test fakes.
 */
public class TailorStore {

    /** Stored tailored resume; profileId joins the full projection at download time (C2 rendering). */
    public record Stored(UUID ownerId, String cacheKey, TailorResponseDto response, UUID profileId) {

        public Stored(UUID ownerId, String cacheKey, TailorResponseDto response) {
            this(ownerId, cacheKey, response, null);
        }
    }

    static final Duration CACHE_TTL = Duration.ofHours(1);
    static final Duration TAILORED_TTL = Duration.ofHours(24);

    private final StringRedisTemplate redis;
    private final JsonMapper mapper = JsonMapper.builder().addModule(new JavaTimeModule()).build();

    public TailorStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public Optional<TailorResponseDto> findCache(String cacheKey) {
        String json = get(cacheKey);
        if (json == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(mapper.readValue(json, TailorResponseDto.class));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    public void saveCache(String cacheKey, TailorResponseDto response) {
        set(cacheKey, response, CACHE_TTL);
    }

    public Optional<Stored> findTailored(UUID tailorId) {
        String json = get(tailoredKey(tailorId));
        if (json == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(mapper.readValue(json, Stored.class));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    public void saveTailored(Stored stored) {
        if (stored != null && stored.response() != null && stored.response().tailorId() != null) {
            set(tailoredKey(UUID.fromString(stored.response().tailorId())), stored, TAILORED_TTL);
        }
    }

    /** Deletes this user's cache entries and tailored resumes (account deletion purge). */
    public void deleteByOwner(UUID ownerId) {
        if (redis == null || ownerId == null) {
            return;
        }
        try {
            deleteMatching("tailor:" + ownerId + ":*");
            var keys = redis.keys("tailored:*");
            if (keys == null) {
                return;
            }
            for (String key : keys) {
                String json = redis.opsForValue().get(key);
                if (json != null && mapper.readTree(json).path("ownerId").asText().equals(ownerId.toString())) {
                    redis.delete(key);
                }
            }
        } catch (Exception e) {
            // A cache failure must not fail the purge.
        }
    }

    private void deleteMatching(String pattern) {
        var keys = redis.keys(pattern);
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
    }

    private String get(String key) {
        if (redis == null) {
            return null;
        }
        try {
            return redis.opsForValue().get(key);
        } catch (Exception e) {
            return null;
        }
    }

    private void set(String key, Object value, Duration ttl) {
        if (redis == null) {
            return;
        }
        try {
            redis.opsForValue().set(key, mapper.writeValueAsString(value), ttl);
        } catch (Exception e) {
            // A cache failure must not fail tailoring.
        }
    }

    static String tailoredKey(UUID tailorId) {
        return "tailored:" + tailorId;
    }

    static String cacheKey(UUID ownerId, String profileVersionHash, String jobId) {
        return "tailor:" + ownerId + ":" + profileVersionHash + ":" + jobId;
    }
}
