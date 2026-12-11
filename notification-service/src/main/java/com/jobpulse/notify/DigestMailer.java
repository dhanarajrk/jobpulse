package com.jobpulse.notify;

import com.jobpulse.common.Metrics;
import com.jobpulse.common.dto.ScoredJobDto;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

/** Builds and sends the daily digest email. Content is built separately so tests need no SMTP server. */
@Service
public class DigestMailer {

    private final JavaMailSender mailSender;
    private final NotifyProperties props;
    private final MeterRegistry meters;

    public DigestMailer(JavaMailSender mailSender, NotifyProperties props) {
        this(mailSender, props, (MeterRegistry) null);
    }

    public DigestMailer(JavaMailSender mailSender, NotifyProperties props, MeterRegistry meters) {
        this.mailSender = mailSender;
        this.props = props;
        this.meters = meters;
    }

    @Autowired
    public DigestMailer(JavaMailSender mailSender, NotifyProperties props,
            ObjectProvider<MeterRegistry> meters) {
        this(mailSender, props, meters.getIfAvailable());
    }

    public void send(SavedSearch search, List<ScoredJobDto> jobs, String unsubscribeUrl) {
        EmailContent content = buildContent(search, jobs, unsubscribeUrl);
        try {
            MimeMessage message = mailSender.createMimeMessage();
            message.setFrom(props.from());
            message.setRecipient(jakarta.mail.Message.RecipientType.TO,
                    new jakarta.mail.internet.InternetAddress(search.getOwnerEmail()));
            message.setSubject(content.subject(), "UTF-8");
            message.setHeader("List-Unsubscribe", "<" + unsubscribeUrl + ">");
            message.setHeader("List-Unsubscribe-Post", "List-Unsubscribe=One-Click");

            MimeBodyPart textPart = new MimeBodyPart();
            textPart.setText(content.text(), StandardCharsets.UTF_8.name());
            MimeBodyPart htmlPart = new MimeBodyPart();
            htmlPart.setContent(content.html(), "text/html; charset=UTF-8");
            MimeMultipart alternative = new MimeMultipart("alternative");
            alternative.addBodyPart(textPart);
            alternative.addBodyPart(htmlPart);
            message.setContent(alternative);

            mailSender.send(message);
            Metrics.increment(meters, "digest_emails_sent_total");
        } catch (MessagingException e) {
            throw new IllegalStateException("Could not send digest email", e);
        }
    }

    public EmailContent buildContent(SavedSearch search, List<ScoredJobDto> jobs, String unsubscribeUrl) {
        String subject = jobs.size() + " new jobs for " + search.getName();
        String manageUrl = props.appBaseUrl() + "/saved-searches";
        StringBuilder text = new StringBuilder(subject).append("\n\n");
        StringBuilder html = new StringBuilder("<html><body><h2>").append(esc(subject))
                .append("</h2><ul>");
        for (ScoredJobDto job : jobs) {
            text.append(job.title()).append("\n")
                    .append(job.company()).append(" - ").append(job.location()).append("\n")
                    .append("Score: ").append(Math.round(job.score()))
                    .append(" | Posted: ").append(posted(job)).append("\n")
                    .append("Apply: ").append(job.applyUrl()).append("\n\n");
            html.append("<li><a href=\"").append(esc(job.applyUrl())).append("\">")
                    .append(esc(job.title())).append("</a><br>")
                    .append(esc(job.company())).append(" - ").append(esc(job.location()))
                    .append("<br>Score: ").append(Math.round(job.score()))
                    .append(" | Posted: ").append(posted(job)).append("</li>");
        }
        text.append("Unsubscribe from these digest emails: ").append(unsubscribeUrl).append("\n")
                .append("Manage saved searches: ").append(manageUrl).append("\n");
        html.append("</ul><p><a href=\"").append(esc(unsubscribeUrl))
                .append("\">Unsubscribe from these digest emails</a></p>")
                .append("<p><a href=\"").append(esc(manageUrl)).append("\">Manage saved searches</a></p>")
                .append("</body></html>");
        return new EmailContent(subject, text.toString(), html.toString());
    }

    private String posted(ScoredJobDto job) {
        return job.postedAt() == null ? "date unknown"
                : LocalDate.ofInstant(job.postedAt(), ZoneOffset.UTC).toString();
    }

    private String esc(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    public record EmailContent(String subject, String text, String html) {
    }
}
