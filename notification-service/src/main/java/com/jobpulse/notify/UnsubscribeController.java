package com.jobpulse.notify;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public unsubscribe (spec 21.4): GET only shows a confirmation page so link scanners cannot
 * unsubscribe by prefetching; the button (or an RFC 8058 one-click POST) does the disabling.
 */
@RestController
public class UnsubscribeController {

    private final UnsubscribeTokenService tokens;
    private final SavedSearchService service;

    public UnsubscribeController(UnsubscribeTokenService tokens, SavedSearchService service) {
        this.tokens = tokens;
        this.service = service;
    }

    @GetMapping(value = "/api/unsubscribe", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> confirm(@RequestParam(required = false) String token) {
        try {
            tokens.verify(token);
        } catch (InvalidUnsubscribeTokenException e) {
            return html(HttpStatus.BAD_REQUEST, page("Invalid link",
                    "<p>This unsubscribe link is invalid or has expired.</p>"));
        }
        String form = "<p>Click below to stop daily digest emails for this saved search.</p>"
                + "<form method=\"post\" action=\"/api/unsubscribe\">"
                + "<input type=\"hidden\" name=\"token\" value=\"" + token + "\">"
                + "<button type=\"submit\">Unsubscribe from digest emails</button></form>";
        return html(HttpStatus.OK, page("Unsubscribe", form));
    }

    @PostMapping(value = "/api/unsubscribe", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> unsubscribe(@RequestParam(required = false) String token) {
        try {
            service.disableById(tokens.verify(token));
        } catch (InvalidUnsubscribeTokenException e) {
            return html(HttpStatus.BAD_REQUEST, page("Invalid link",
                    "<p>This unsubscribe link is invalid or has expired.</p>"));
        } catch (SavedSearchNotFoundException e) {
            return html(HttpStatus.NOT_FOUND, page("Not found",
                    "<p>This saved search no longer exists.</p>"));
        }
        return html(HttpStatus.OK, page("Unsubscribed",
                "<p>You have been unsubscribed from digest emails for this saved search.</p>"));
    }

    private ResponseEntity<String> html(HttpStatus status, String body) {
        return ResponseEntity.status(status).contentType(MediaType.TEXT_HTML).body(body);
    }

    private String page(String title, String body) {
        return "<!doctype html><html><head><title>" + title + "</title></head><body><h1>" + title
                + "</h1>" + body + "</body></html>";
    }
}
