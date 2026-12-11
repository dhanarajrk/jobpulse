package com.jobpulse.resume;

import com.jobpulse.common.Locations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.skills.SkillCatalog;
import com.jobpulse.common.skills.SkillMatcher;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ResumeControllerTest {

    private static final String RESUME = String.join("\n",
            "Priya Sharma",
            "Java Developer",
            "priya@example.com | Bengaluru, Karnataka",
            "Skills",
            "Java, Spring Boot",
            "Experience",
            "Software Engineer",
            "Acme Corp",
            "Jan 2025 - Jun 2025",
            "- Built REST APIs");

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final CandidateProfileRepository repository = mock(CandidateProfileRepository.class);
    private final ResumeService service = new ResumeService(
            new ResumeTextExtractor(),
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
            () -> UUID.randomUUID(),
            objectMapper);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new ResumeController(service)).build();

    @BeforeEach
    void storeTheProfile() {
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void uploadsPdfAndReturnsProfileWithContact() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "resume.pdf", MediaType.APPLICATION_PDF_VALUE,
                ResumeFixtures.pdf(RESUME));

        mockMvc.perform(multipart("/api/resumes").file(file))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profileId").exists())
                .andExpect(jsonPath("$.profile.fullName").value("Priya Sharma"))
                .andExpect(jsonPath("$.profile.contact.email").value("priya@example.com"))
                .andExpect(jsonPath("$.profile.skills").isArray())
                .andExpect(jsonPath("$.profile.skills[*].name", hasItem("Java")));
    }

    @Test
    void uploadsDocx() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "resume.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                ResumeFixtures.docx("Education: B.Tech"));

        mockMvc.perform(multipart("/api/resumes").file(file))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.profile.country").value("IN"));
    }

    @Test
    void rejectsRenamedExecutableWithProblemJson() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "resume.pdf", MediaType.APPLICATION_PDF_VALUE,
                "MZ fake executable".getBytes());

        mockMvc.perform(multipart("/api/resumes").file(file))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Only PDF and DOCX files are accepted."));
    }

    @Test
    void rejectsFileOverFiveMegabytesWithProblemJson() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "resume.pdf", MediaType.APPLICATION_PDF_VALUE,
                new byte[(int) ResumeTextExtractor.MAX_BYTES + 1]);

        mockMvc.perform(multipart("/api/resumes").file(file))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void neverLogsResumeText() throws Exception {
        String secret = "SECRET_MARKER_8f14e45f";
        Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        root.addAppender(appender);
        try {
            mockMvc.perform(multipart("/api/resumes").file(new MockMultipartFile("file", "resume.pdf",
                            MediaType.APPLICATION_PDF_VALUE, ResumeFixtures.pdf(secret))))
                    .andExpect(status().isOk());
        } finally {
            root.detachAppender(appender);
        }

        assertThat(appender.list).noneMatch(event -> event.getFormattedMessage().contains(secret));
    }

    /** B2 log scan: resume text, email, phone and bearer token from fixtures never reach the logs. */
    @Test
    void neverLogsEmailPhoneOrToken() throws Exception {
        String email = "logscan-secret@example.com";
        String phone = "+91-9876543210";
        String token = "TOKEN_MARKER_12345";
        String text = String.join("\n", "Scan User", "Java Developer", email + " | " + phone,
                "Skills", "Java, Spring Boot", "Experience", "Software Engineer", "Acme Corp",
                "Jan 2025 - Jun 2025", "- Built REST APIs");
        Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        root.addAppender(appender);
        try {
            mockMvc.perform(multipart("/api/resumes")
                            .file(new MockMultipartFile("file", "resume.pdf", MediaType.APPLICATION_PDF_VALUE,
                                    ResumeFixtures.pdf(text)))
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk());
        } finally {
            root.detachAppender(appender);
        }

        assertThat(appender.list).noneMatch(event -> {
            String logged = event.getFormattedMessage() + event.toString() + event.getMDCPropertyMap();
            return logged.contains(email) || logged.contains(phone) || logged.contains(token);
        });
    }
}
