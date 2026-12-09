package com.jobpulse.resume;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class ResumeControllerTest {

    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new ResumeController(new ResumeTextExtractor(new PiiStripper())))
            .build();

    @Test
    void uploadsPdfAndReturnsCleanedText() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "resume.pdf", MediaType.APPLICATION_PDF_VALUE,
                ResumeFixtures.pdf("Java developer\njohn@example.com\nSkills: Spring Boot"));

        mockMvc.perform(multipart("/api/resumes").file(file))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value(containsString("Spring Boot")))
                .andExpect(jsonPath("$.text").value(not(containsString("john@example.com"))));
    }

    @Test
    void uploadsDocx() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "resume.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                ResumeFixtures.docx("Education: B.Tech"));

        mockMvc.perform(multipart("/api/resumes").file(file))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value(containsString("B.Tech")));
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
}
