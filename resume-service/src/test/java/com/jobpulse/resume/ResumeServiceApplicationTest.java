package com.jobpulse.resume;

import static org.assertj.core.api.Assertions.assertThat;

import com.jobpulse.resume.CandidateProfile;
import com.jobpulse.resume.CandidateProfileRepository;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class JobpulseApplicationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17-alpine");

    @Container
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.data.redis.host", REDIS::getHost);
        registry.add("spring.data.redis.port", () -> REDIS.getMappedPort(6379));
        registry.add("spring.data.redis.password", () -> "");
    }

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    CandidateProfileRepository repository;

    @Test
    void contextLoadsAndFlywayCreatesCandidateProfile() {
        Integer tables = jdbcTemplate.queryForObject(
                "select count(*) from information_schema.tables where table_name = 'candidate_profile'",
                Integer.class);
        assertThat(tables).isEqualTo(1);
    }

    @Test
    void storesProfileJsonInJsonbColumn() {
        UUID id = UUID.randomUUID();
        UUID ownerId = UUID.randomUUID();
        repository.saveAndFlush(new CandidateProfile(id, ownerId,
                "{\"fullName\":\"Test User\",\"isFresher\":true}"));

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "select owner_id, profile_json::text as profile_json from candidate_profile where id = ?", id);

        assertThat(row.get("owner_id").toString()).isEqualTo(ownerId.toString());
        assertThat((String) row.get("profile_json")).contains("Test User").contains("isFresher");
    }
}
