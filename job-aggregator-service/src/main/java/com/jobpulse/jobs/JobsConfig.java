package com.jobpulse.jobs;

import com.jobpulse.common.skills.SkillMatcher;
import com.jobpulse.common.Locations;
import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;

/** Wires the job sources and search pipeline (spec 9). */
@Configuration
public class JobsConfig {

    @Bean
    Resilience resilience() {
        return new Resilience();
    }

    @Bean
    Companies companies() {
        return new Companies();
    }

    @Bean
    JobSource greenhouseSource(Resilience resilience, Companies companies) {
        return new GreenhouseSource(resilience, companies);
    }

    @Bean
    JobSource leverSource(Resilience resilience, Companies companies) {
        return new LeverSource(resilience, companies);
    }

    @Bean
    JobSource ashbySource(Resilience resilience, Companies companies) {
        return new AshbySource(resilience, companies);
    }

    @Bean
    JobSource jsearchSource() {
        return new JSearchSource();
    }

    @Bean
    JobSource adzunaSource() {
        return new AdzunaSource();
    }

    @Bean
    LocationResolver locationResolver(Locations locations) {
        return new LocationResolver(locations);
    }

    @Bean
    SourceResultCache sourceResultCache(StringRedisTemplate redis) {
        return new SourceResultCache(redis);
    }

    @Bean
    SearchStateStore searchStateStore(StringRedisTemplate redis) {
        return new SearchStateStore(redis);
    }

    @Bean
    TailorStore tailorStore(StringRedisTemplate redis) {
        return new TailorStore(redis);
    }

    @Bean
    JobSearchService jobSearchService(java.util.List<JobSource> sources, SkillMatcher skillMatcher,
            LocationResolver locationResolver, SourceResultCache cache, ObjectProvider<MeterRegistry> meters) {
        // One budget per source covering ALL its boards sequentially: cold Greenhouse/Lever fetches
        // legitimately take 10-40s, so 8s guaranteed a TimeoutException chip even when every slug worked.
        return new JobSearchService(sources, skillMatcher, locationResolver, Duration.ofSeconds(90), cache,
                meters.getIfAvailable());
    }
}
