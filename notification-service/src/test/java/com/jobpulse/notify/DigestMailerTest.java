package com.jobpulse.notify;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jobpulse.common.dto.ScoredJobDto;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.mail.internet.MimeMessage;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.javamail.JavaMailSender;

class DigestMailerTest {

    private final NotifyProperties props =
            new NotifyProperties("http://localhost:5173", "digest@localhost", 50, "test-secret");
    private final SavedSearch search = new SavedSearch(UUID.randomUUID(), UUID.randomUUID(),
            "me@example.com", "Java jobs", "{}", "{}", true);

    private ScoredJobDto scored(String title, double score) {
        return new ScoredJobDto("j-" + title, "test", title, "Acme", "Pune, India", "IN", "Maharashtra", "Pune",
                false, "full-time", null, "description with secret resume text", "https://example.com/apply",
                Instant.parse("2026-01-02T00:00:00Z"), Instant.now(), List.of("Java"),
                score, List.of(), List.of(), List.of());
    }

    @Test
    void contentHasSubjectJobsAndUnsubscribeButNoPersonalData() {
        DigestMailer mailer = new DigestMailer(mock(JavaMailSender.class), props);
        String url = "http://localhost:5173/api/unsubscribe?token=abc.def";
        var content = mailer.buildContent(search, List.of(scored("Java Developer", 82)), url);

        assertTrue(content.subject().equals("1 new jobs for Java jobs"));
        assertTrue(content.text().contains("Java Developer"));
        assertTrue(content.text().contains("Acme"));
        assertTrue(content.text().contains("https://example.com/apply"));
        assertTrue(content.html().contains(url));
        assertFalse(content.text().contains("me@example.com"));
        assertFalse(content.html().contains("me@example.com"));
        assertFalse(content.text().contains("secret resume text"));
        assertFalse(content.html().contains("description with secret"));
    }

    @Test
    void sendSetsListUnsubscribeHeaders() throws Exception {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        MimeMessage message = mock(MimeMessage.class);
        when(mailSender.createMimeMessage()).thenReturn(message);
        DigestMailer mailer = new DigestMailer(mailSender, props);
        String url = "http://localhost:5173/api/unsubscribe?token=abc.def";

        mailer.send(search, List.of(scored("Java Developer", 82)), url);

        verify(message).setHeader("List-Unsubscribe", "<" + url + ">");
        verify(message).setHeader("List-Unsubscribe-Post", "List-Unsubscribe=One-Click");
        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        verify(message).setSubject(subject.capture(), org.mockito.ArgumentMatchers.eq("UTF-8"));
        assertTrue(subject.getValue().startsWith("1 new jobs for Java jobs"));
        verify(mailSender).send(message);
    }

    @Test
    void sendIncrementsDigestCounter() throws Exception {
        JavaMailSender mailSender = mock(JavaMailSender.class);
        when(mailSender.createMimeMessage()).thenReturn(mock(MimeMessage.class));
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        DigestMailer mailer = new DigestMailer(mailSender, props, registry);

        mailer.send(search, List.of(scored("Java Developer", 82)), "http://localhost:5173/unsubscribe");

        org.assertj.core.api.Assertions.assertThat(
                registry.find("digest_emails_sent_total").counter().count()).isEqualTo(1.0);
    }
}
