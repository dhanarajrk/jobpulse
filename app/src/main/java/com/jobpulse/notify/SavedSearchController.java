package com.jobpulse.notify;

import com.jobpulse.resume.ProfileNotFoundException;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/saved-searches")
public class SavedSearchController {

    private final SavedSearchService service;

    public SavedSearchController(SavedSearchService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<SavedSearchService.SavedSearchView> create(@RequestBody CreateSavedSearchRequest req) {
        var view = service.create(req);
        return ResponseEntity.created(URI.create("/api/saved-searches/" + view.id())).body(view);
    }

    @GetMapping
    public List<SavedSearchService.SavedSearchView> list() {
        return service.listMine();
    }

    @PatchMapping("/{id}")
    public SavedSearchService.SavedSearchView update(@PathVariable UUID id,
            @RequestBody UpdateSavedSearchRequest req) {
        return service.updateMine(id, req);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        service.deleteMine(id);
        return ResponseEntity.noContent().build();
    }

    @ExceptionHandler({SavedSearchNotFoundException.class, ProfileNotFoundException.class})
    public ProblemDetail notFound(RuntimeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(SavedSearchValidationException.class)
    public ProblemDetail badRequest(SavedSearchValidationException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }
}
