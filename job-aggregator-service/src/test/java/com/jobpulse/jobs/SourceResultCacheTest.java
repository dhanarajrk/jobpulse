package com.jobpulse.jobs;

import com.jobpulse.common.Scope;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.skills.SkillCatalog;
import com.jobpulse.common.skills.SkillMatcher;
import com.jobpulse.common.Locations;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

class SourceResultCacheTest {

    private SkillMatcher skillMatcher;
    private LocationResolver locationResolver;

    @BeforeEach
    void setUp() {
        skillMatcher = new SkillMatcher(new SkillCatalog(new ObjectMapper()));
        locationResolver = new LocationResolver(new Locations(new ObjectMapper()));
    }

    private JobSearchService service(JobSource source, SourceResultCache cache) {
        return new JobSearchService(List.of(source), skillMatcher, locationResolver, Duration.ofSeconds(2), cache);
    }

    private static SearchRequest request() {
        return request(false);
    }

    private static SearchRequest request(boolean refresh) {
        return new SearchRequest("IN", Scope.COUNTRY, null, List.of(), 7, false, false,
                List.of("Software Engineer"), List.of("Java", "Spring Boot"), 36, false, refresh, List.of());
    }

    private static RawJob raw() {
        return new RawJob("test", "1", "Software Engineer", "Acme", "Bengaluru", false,
                Instant.now(), null, "Java Spring Boot", null, null);
    }

    private static JobSource countingSource(AtomicInteger calls) {
        return new JobSource() {
            @Override
            public String id() {
                return "test";
            }

            @Override
            public boolean supports(SearchRequest request) {
                return true;
            }

            @Override
            public List<RawJob> fetch(SearchRequest request) {
                calls.incrementAndGet();
                return List.of(raw());
            }
        };
    }

    @SuppressWarnings("unchecked")
    private static StringRedisTemplate redis(AtomicReference<String> stored) {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        ValueOperations<String, String> ops = mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(ops);
        when(ops.get(anyString())).thenAnswer(invocation -> stored.get());
        doAnswer(invocation -> {
            stored.set(invocation.getArgument(1));
            return null;
        }).when(ops).set(anyString(), anyString(), any(Duration.class));
        return redis;
    }

    @Test
    void cacheHitAvoidsSecondUpstreamCall() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        AtomicReference<String> stored = new AtomicReference<>();
        JobSearchService service = service(countingSource(calls), new SourceResultCache(redis(stored)));

        assertThat(service.search(request())).hasSize(1);
        // Cache writes are fire-and-forget now; wait for the async put to land.
        long deadline = System.nanoTime() + Duration.ofSeconds(2).toNanos();
        while (stored.get() == null && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertThat(service.search(request())).hasSize(1);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void redisDownStillReturnsLiveResults() {
        AtomicInteger calls = new AtomicInteger();
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenThrow(new RedisConnectionFailureException("down"));
        JobSearchService service = service(countingSource(calls), new SourceResultCache(redis));

        assertThat(service.search(request())).hasSize(1);
        assertThat(calls.get()).isEqualTo(1);
    }

    @Test
    void refreshBypassesTheCachedRead() {
        AtomicInteger calls = new AtomicInteger();
        JobSearchService service = service(countingSource(calls), new SourceResultCache(redis(new AtomicReference<>())));

        assertThat(service.search(request())).hasSize(1);
        assertThat(service.search(request(true))).hasSize(1);
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void putTruncatesLongDescriptions() {
        AtomicReference<String> stored = new AtomicReference<>();
        SourceResultCache cache = new SourceResultCache(redis(stored));
        RawJob big = new RawJob("test", "1", "Software Engineer", "Acme", "Bengaluru", false,
                Instant.now(), null, "x".repeat(5000), null, null);

        cache.put("test", request(), List.of(big));

        assertThat(cache.get("test", request()).get(0).description()).hasSize(4000);
    }

    @Test
    void cacheKeyIsNamespacedBySource() {
        SearchRequest request = request();

        assertThat(SourceResultCache.key("adzuna", request)).startsWith("jobs:adzuna:");
        assertThat(SourceResultCache.key("adzuna", request)).isEqualTo(SourceResultCache.key("adzuna", request));
        assertThat(SourceResultCache.key("greenhouse", request)).isNotEqualTo(SourceResultCache.key("adzuna", request));
    }
}
