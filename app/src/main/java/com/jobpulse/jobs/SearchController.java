package com.jobpulse.jobs;

import com.jobpulse.resume.ProfileNotFoundException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/searches")
public class SearchController {

    public record CreatedSearch(UUID searchId) {
    }

    private final SearchService service;

    public SearchController(SearchService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<CreatedSearch> create(@RequestBody CreateSearchRequest request) {
        SearchState state = service.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(new CreatedSearch(state.searchId()));
    }

    @GetMapping(value = "/{id}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@PathVariable UUID id) {
        return service.stream(id);
    }

    @GetMapping("/{id}/results")
    public SearchResults results(@PathVariable UUID id) {
        return service.results(id);
    }

    @GetMapping("/{id}/deeplinks")
    public List<PortalLink> deeplinks(@PathVariable UUID id) {
        return service.deeplinks(id);
    }

    @ExceptionHandler(SearchNotFoundException.class)
    ProblemDetail searchNotFound(SearchNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Search not found.");
    }

    @ExceptionHandler(ProfileNotFoundException.class)
    ProblemDetail profileNotFound(ProfileNotFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Profile not found.");
    }

    @ExceptionHandler({SearchValidationException.class, HttpMessageNotReadableException.class})
    ProblemDetail invalid(Exception e) {
        String detail = e instanceof SearchValidationException validation
                ? validation.getMessage() : "The search request is invalid.";
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
    }
}
