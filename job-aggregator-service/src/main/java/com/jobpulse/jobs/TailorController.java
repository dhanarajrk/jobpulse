package com.jobpulse.jobs;

import com.jobpulse.common.dto.TailorResponseDto;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Browser tailor endpoints (spec 14): POST is the only trigger; PUT stores user edits. Owner checks live in the service. */
@RestController
@RequestMapping("/api")
public class TailorController {

    private final TailorService service;

    public TailorController(TailorService service) {
        this.service = service;
    }

    @PostMapping("/searches/{searchId}/jobs/{jobId}/tailor")
    public TailorResponseDto tailor(@PathVariable UUID searchId, @PathVariable String jobId,
            @RequestParam(required = false, defaultValue = "false") boolean regenerate) {
        return service.tailor(searchId, jobId, regenerate);
    }

    @GetMapping("/tailor/status")
    public Map<String, String> tailorStatus() {
        String current = service.currentTailorModel();
        return Map.of("currentModel", current == null ? "" : current);
    }

    @PutMapping("/tailored/{tailorId}")
    public TailorResponseDto edit(@PathVariable UUID tailorId, @RequestBody TailorResponseDto edits) {
        return service.edit(tailorId, edits);
    }

    @GetMapping("/tailored/{tailorId}/resume.pdf")
    public ResponseEntity<byte[]> resumePdf(@PathVariable UUID tailorId) {
        return download(service.downloadPdf(tailorId));
    }

    @GetMapping("/tailored/{tailorId}/resume.docx")
    public ResponseEntity<byte[]> resumeDocx(@PathVariable UUID tailorId) {
        return download(service.downloadDocx(tailorId));
    }

    private static ResponseEntity<byte[]> download(TailorService.Downloaded downloaded) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(downloaded.contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + downloaded.fileName() + "\"")
                .contentLength(downloaded.content().length)
                .body(downloaded.content());
    }

    @ExceptionHandler({SearchNotFoundException.class, ProfileNotFoundException.class, TailorNotFoundException.class})
    ProblemDetail notFound(RuntimeException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }
}
