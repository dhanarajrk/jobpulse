package com.jobpulse.resume;

import com.jobpulse.common.Locations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.skills.SkillCatalog;
import com.jobpulse.common.skills.SkillMatcher;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ResumeServiceTest {

    private static final String RAW = """
            Priya Sharma
            Java Developer
            priya@example.com | Bengaluru, Karnataka
            Skills
            Java, Spring Boot
            Experience
            Software Engineer
            Acme
            Jan 2025 - Jun 2025
            - Built REST APIs
            """;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ResumeTextExtractor extractor = mock(ResumeTextExtractor.class);
    private final CandidateProfileRepository repository = mock(CandidateProfileRepository.class);
    private final UUID ownerId = UUID.randomUUID();
    private final ResumeService service = new ResumeService(
            extractor,
            new ContactExtractor(new Locations(objectMapper)),
            new ProfileParser(
                    new RuleBasedProfileParser(new SkillMatcher(new SkillCatalog(objectMapper)),
                            new Locations(objectMapper), new TitleRules(objectMapper)),
                    new AiProviderChain(List.of(), Duration.ofSeconds(15), Duration.ofMinutes(5),
                            Duration.ofSeconds(10)),
                    new PiiStripper(),
                    new SkillMatcher(new SkillCatalog(objectMapper)),
                    new Locations(objectMapper)),
            repository,
            () -> ownerId,
            objectMapper);

    @Test
    void storesFullProfileForTheOwnerAndReturnsIt() {
        when(extractor.extractRaw(any())).thenReturn(RAW);
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        UploadedProfile result = service.parse(new byte[] {1});

        assertThat(result.profileId()).isNotNull();
        assertThat(result.profile().fullName()).isEqualTo("Priya Sharma");
        assertThat(result.profile().contact().email()).isEqualTo("priya@example.com");
        assertThat(result.profile().llm().contact()).isNull();

        ArgumentCaptor<CandidateProfile> saved = ArgumentCaptor.forClass(CandidateProfile.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getOwnerId()).isEqualTo(ownerId);
        assertThat(saved.getValue().getProfileJson()).contains("\"skills\"").contains("priya@example.com");
    }

    @Test
    void timesOutASlowParseInsteadOfWaitingForever() {
        ProfileParser slowParser = mock(ProfileParser.class);
        when(slowParser.parseWithSource(any(), any())).thenAnswer(invocation -> {
            Thread.sleep(5_000);
            return null;
        });
        when(extractor.extractRaw(any())).thenReturn(RAW);
        ResumeService slow = new ResumeService(extractor, new ContactExtractor(new Locations(objectMapper)),
                slowParser, repository, () -> ownerId, objectMapper,
                java.util.concurrent.Executors.newFixedThreadPool(1), Duration.ofMillis(150));

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> slow.parse(new byte[] {1}))
                .isInstanceOfSatisfying(ResumeRejectedException.class,
                        error -> assertThat(error.status())
                                .isEqualTo(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE));
    }
}
