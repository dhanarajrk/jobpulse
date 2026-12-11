package com.jobpulse.jobs;

import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;

/** Persists search state under `search:{searchId}` with a 1 hour TTL (spec 9.7). Failures never fail a search. */
public class SearchStateStore {

    private static final Duration TTL = Duration.ofHours(1);

    private final StringRedisTemplate redis;
    private final JsonMapper mapper = JsonMapper.builder().addModule(new JavaTimeModule()).build();

    public SearchStateStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void save(SearchState state) {
        if (redis == null) {
            return;
        }
        try {
            redis.opsForValue().set(key(state.searchId()), mapper.writeValueAsString(state), TTL);
        } catch (Exception e) {
            // A cache failure must not fail the search.
        }
    }

    public Optional<SearchState> find(UUID searchId) {
        if (redis == null) {
            return Optional.empty();
        }
        try {
            String json = redis.opsForValue().get(key(searchId));
            return json == null ? Optional.empty() : Optional.of(mapper.readValue(json, SearchState.class));
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    /** Deletes every saved state owned by this user (account deletion purge). */
    public void deleteByOwner(UUID ownerId) {
        if (redis == null || ownerId == null) {
            return;
        }
        try {
            // shortcut: KEYS scan, fine at this scale; switch to a per-owner index if search volume grows.
            var keys = redis.keys("search:*");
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

    static String key(UUID searchId) {
        return "search:" + searchId;
    }
}
