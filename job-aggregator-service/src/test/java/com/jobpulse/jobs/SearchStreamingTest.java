package com.jobpulse.jobs;

import com.jobpulse.common.Scope;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.skills.SkillCatalog;
import com.jobpulse.common.skills.SkillMatcher;
import com.jobpulse.common.Locations;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.Test;

class SearchStreamingTest {

    private static SearchRequest request() {
        return new SearchRequest("IN", Scope.COUNTRY, null, List.of(), 7, false, false,
                List.of("Software Engineer"), List.of("Java", "Spring Boot"), 36, false);
    }

    private static JobSource good() {
        return source("good", List.of(new RawJob("good", "1", "Software Engineer", "Acme", "Bengaluru",
                false, Instant.now(), "https://acme/jobs/1", "Java Spring Boot", null, null)));
    }

    private static JobSource failing() {
        return new JobSource() {
            @Override
            public String id() {
                return "failing";
            }

            @Override
            public boolean supports(SearchRequest request) {
                return true;
            }

            @Override
            public List<RawJob> fetch(SearchRequest request) {
                throw new RuntimeException("boom");
            }
        };
    }

    private static JobSource source(String id, List<RawJob> jobs) {
        return new JobSource() {
            @Override
            public String id() {
                return id;
            }

            @Override
            public boolean supports(SearchRequest request) {
                return true;
            }

            @Override
            public List<RawJob> fetch(SearchRequest request) {
                return jobs;
            }
        };
    }

    private JobSearchService service(List<JobSource> sources) {
        ObjectMapper mapper = new ObjectMapper();
        return new JobSearchService(sources, new SkillMatcher(new SkillCatalog(mapper)),
                new LocationResolver(new Locations(mapper)), Duration.ofSeconds(2));
    }

    @Test
    void emitsStartedThenBatchOrErrorPerSource() {
        List<String> events = new CopyOnWriteArrayList<>();
        service(List.of(good(), failing())).searchStreaming(request(), new SourceListener() {
            @Override
            public void started(String source) {
                events.add("started:" + source);
            }

            @Override
            public void jobs(String source, List<Job> batch) {
                events.add("jobs:" + source + ":" + batch.size());
            }

            @Override
            public void error(String source, String message) {
                events.add("error:" + source + ":" + message);
            }
        });

        assertThat(events).containsSubsequence("started:good", "started:failing");
        assertThat(events).contains("jobs:good:1", "error:failing:boom");
    }

    @Test
    void collectingSearchStillReturnsGoodJobsWhenOneSourceFails() {
        assertThat(service(List.of(failing(), good())).search(request()))
                .extracting(Job::title).containsExactly("Software Engineer");
    }
}
