package com.jobpulse.matching;

import com.jobpulse.common.dto.TailorRequestDto;
import com.jobpulse.common.dto.TailorResponseDto;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Internal only: click-triggered tailoring (spec 14.5). Reached via X-Internal-Key, never through the gateway. */
@RestController
public class TailorController {

    private final TailorAgentService service;

    public TailorController(TailorAgentService service) {
        this.service = service;
    }

    public record TailorStatus(String currentModel) {
    }

    @GetMapping("/internal/tailor/status")
    public TailorStatus status() {
        String current = service.currentModel();
        return new TailorStatus(current == null ? "" : current);
    }

    @PostMapping("/internal/tailor")
    public TailorResponseDto tailor(@RequestBody TailorRequestDto request) {
        return service.tailor(request);
    }
}
