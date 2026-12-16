package com.jobpulse.jobs;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.OwnerResolver;
import com.jobpulse.common.dto.FullProfileDto;
import com.jobpulse.common.dto.JobDto;
import com.jobpulse.common.dto.ScoreBreakdownDto;
import com.jobpulse.common.dto.ScoredJobDto;
import com.jobpulse.common.dto.TailorProfileDto;
import com.jobpulse.common.dto.TailorRequestDto;
import com.jobpulse.common.dto.TailorResponseDto;
import com.jobpulse.render.ResumeRenderer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Click-only tailoring orchestration (spec 14): owner-checked search state from Redis, PII-free llm profile,
 * 1h result cache keyed by profile hash, then matching-service. Runs only when the endpoint is called —
 * never automatically, in the background, or in bulk.
 */
@Service
public class TailorService {

    static final int MAX_DESCRIPTION_CHARS = 6000;

    private final SearchService searches;
    private final ProfileClient profiles;
    private final TailorClient tailorClient;
    private final TailorStore store;
    private final OwnerResolver ownerResolver;
    private final ObjectMapper mapper;
    private final ResumeRenderer renderer;

    public TailorService(SearchService searches, ProfileClient profiles, TailorClient tailorClient,
            TailorStore store, OwnerResolver ownerResolver, ObjectMapper mapper) {
        this(searches, profiles, tailorClient, store, ownerResolver, mapper, new ResumeRenderer());
    }

    @Autowired
    public TailorService(SearchService searches, ProfileClient profiles, TailorClient tailorClient,
            TailorStore store, OwnerResolver ownerResolver, ObjectMapper mapper, ResumeRenderer renderer) {
        this.searches = searches;
        this.profiles = profiles;
        this.tailorClient = tailorClient;
        this.store = store;
        this.ownerResolver = ownerResolver;
        this.mapper = mapper;
        this.renderer = renderer;
    }

    public TailorResponseDto tailor(UUID searchId, String jobId, boolean regenerate) {
        SearchState state = searches.ownedState(searchId);
        ScoredJobDto scored = state.jobs().stream()
                .filter(job -> jobId != null && jobId.equals(job.id()))
                .findFirst()
                .orElseThrow(() -> new TailorNotFoundException("Job not found: " + jobId));
        TailorProfileDto profile = profiles.fetchLlm(state.profileId());
        String cacheKey = TailorStore.cacheKey(state.ownerId(), profileVersionHash(profile), jobId);
        if (!regenerate) {
            var cached = store.findCache(cacheKey);
            if (cached.isPresent()) {
                return cached.get();
            }
        }
        JobDto job = toJobDto(scored);
        ScoreBreakdownDto breakdown = new ScoreBreakdownDto(scored.score(), 0, 0, 0, 0, 0,
                scored.matchedSkills(), scored.missingSkills());
        TailorResponseDto response = tailorClient.tailor(state.ownerId(), new TailorRequestDto(profile, job, breakdown));
        if (response.tailorId() == null || response.tailorId().isBlank()) {
            response = withId(response, UUID.randomUUID().toString());
        }
        store.saveTailored(new TailorStore.Stored(state.ownerId(), cacheKey, response, state.profileId()));
        store.saveCache(cacheKey, response);
        return response;
    }

    /** Label of the tailor model currently running in matching-service ("" when idle), for live UI polling. */
    public String currentTailorModel() {
        UUID owner = ownerResolver.currentOwnerId();
        return tailorClient.currentModel(owner);
    }

    /** Stores user edits verbatim (spec 14.9): honesty filters apply to AI output only, never to user edits. */
    public TailorResponseDto edit(UUID tailorId, TailorResponseDto edits) {
        TailorStore.Stored stored = ownedStored(tailorId);
        TailorResponseDto updated = edits == null || edits.resume() == null
                ? stored.response() : stored.response().withResume(edits.resume());
        store.saveTailored(new TailorStore.Stored(stored.ownerId(), stored.cacheKey(), updated, stored.profileId()));
        store.saveCache(stored.cacheKey(), updated);
        return updated;
    }

    /** One-page PDF download of the stored resume (C2): full profile supplies name/contact at render time only. */
    public Downloaded downloadPdf(UUID tailorId) {
        return download(tailorId, true);
    }

    public Downloaded downloadDocx(UUID tailorId) {
        return download(tailorId, false);
    }

    public record Downloaded(byte[] content, String fileName, String contentType) {
    }

    private Downloaded download(UUID tailorId, boolean pdf) {
        TailorStore.Stored stored = ownedStored(tailorId);
        FullProfileDto profile = stored.profileId() == null ? null : profiles.fetchFull(stored.profileId());
        byte[] content = pdf ? renderer.toPdf(stored.response(), profile)
                : renderer.toDocx(stored.response(), profile);
        String fileName = ResumeRenderer.fileName(profile == null ? null : profile.fullName(), pdf);
        String contentType = pdf ? "application/pdf"
                : "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
        return new Downloaded(content, fileName, contentType);
    }

    private TailorStore.Stored ownedStored(UUID tailorId) {
        TailorStore.Stored stored = store.findTailored(tailorId)
                .orElseThrow(() -> new TailorNotFoundException("Tailored resume not found: " + tailorId));
        if (!stored.ownerId().equals(ownerResolver.currentOwnerId())) {
            throw new TailorNotFoundException("Tailored resume not found: " + tailorId);
        }
        return stored;
    }

    static JobDto toJobDto(ScoredJobDto scored) {
        String description = scored.description() == null ? "" : scored.description();
        if (description.length() > MAX_DESCRIPTION_CHARS) {
            description = description.substring(0, MAX_DESCRIPTION_CHARS);
        }
        return new JobDto(scored.id(), scored.source(), scored.title(), scored.company(), scored.location(),
                scored.country(), scored.state(), scored.city(), scored.remote(), scored.employmentType(),
                scored.experienceHint(), description, scored.applyUrl(), scored.postedAt(), scored.fetchedAt(),
                scored.skillsDetected());
    }

    private String profileVersionHash(TailorProfileDto profile) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(mapper.writeValueAsString(profile).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("Could not hash profile version", e);
        }
    }

    private static TailorResponseDto withId(TailorResponseDto response, String tailorId) {
        return new TailorResponseDto(tailorId, response.rating(), response.verdict(), response.strengths(),
                response.gaps(), response.atsMatchPercent(), response.beforeAtsMatchPercent(), response.keywords(),
                response.resume(),
                response.metricSuggestions(), response.toolTrace(), response.mode(), response.model());
    }
}
