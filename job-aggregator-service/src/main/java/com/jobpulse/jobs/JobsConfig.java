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
        return new JobSearchService(sources, skillMatcher, locationResolver, Duration.ofSeconds(8), cache,
                meters.getIfAvailable());
    }
}
