package com.jobpulse.matching;

import com.jobpulse.common.dto.RankRequest;
import com.jobpulse.common.dto.ScoredJobDto;
import java.util.List;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Internal only: ranking is deterministic code here, never the LLM. Reached via X-Internal-Key, never through the gateway. */
@RestController
public class ScoringController {

    private final Scorer scorer;

    public ScoringController(Scorer scorer) {
        this.scorer = scorer;
    }

    @PostMapping({"/internal/score", "/internal/scoring/rank"})
    public List<ScoredJobDto> rank(@RequestBody RankRequest request) {
        return scorer.rank(request.profile(), request.jobs(), request.now()).stream()
                .map(ScoredJobView::from)
                .toList();
    }
}
