package com.jobpulse.resume;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.OwnerResolver;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Upload pipeline: raw text, contact from raw, parse (AI first, rule-based fallback), store.
 * Extraction/parsing runs in a bounded pool with a timeout (spec 22.1) so a slow or crafted
 * file cannot occupy request threads without limit; the owner id is read on the request
 * thread because the security context is thread-local.
 */
@Service
public class ResumeService {

    private final ResumeTextExtractor extractor;
    private final ContactExtractor contactExtractor;
    private final ProfileParser parser;
    private final CandidateProfileRepository repository;
    private final OwnerResolver ownerResolver;
    private final ObjectMapper objectMapper;
    private final ExecutorService parsePool;
    private final Duration parseTimeout;

    public ResumeService(
            ResumeTextExtractor extractor,
            ContactExtractor contactExtractor,
            ProfileParser parser,
            CandidateProfileRepository repository,
            OwnerResolver ownerResolver,
            ObjectMapper objectMapper) {
        this(extractor, contactExtractor, parser, repository, ownerResolver, objectMapper,
                new ThreadPoolExecutor(2, 2, 0, TimeUnit.MILLISECONDS,
                        new ArrayBlockingQueue<>(8), new ThreadPoolExecutor.AbortPolicy()),
                Duration.ofSeconds(30));
    }

    @Autowired
    public ResumeService(
            ResumeTextExtractor extractor,
            ContactExtractor contactExtractor,
            ProfileParser parser,
            CandidateProfileRepository repository,
            OwnerResolver ownerResolver,
            ObjectMapper objectMapper,
            @Value("${jobpulse.resume.parse-pool-size:2}") int poolSize,
            @Value("${jobpulse.resume.parse-queue-size:8}") int queueSize,
            @Value("${jobpulse.resume.parse-timeout:30s}") Duration parseTimeout) {
        this(extractor, contactExtractor, parser, repository, ownerResolver, objectMapper,
                new ThreadPoolExecutor(poolSize, poolSize, 0, TimeUnit.MILLISECONDS,
                        new ArrayBlockingQueue<>(queueSize), new ThreadPoolExecutor.AbortPolicy()),
                parseTimeout);
    }

    ResumeService(
            ResumeTextExtractor extractor,
            ContactExtractor contactExtractor,
            ProfileParser parser,
            CandidateProfileRepository repository,
            OwnerResolver ownerResolver,
            ObjectMapper objectMapper,
            ExecutorService parsePool,
            Duration parseTimeout) {
        this.extractor = extractor;
        this.contactExtractor = contactExtractor;
        this.parser = parser;
        this.repository = repository;
        this.ownerResolver = ownerResolver;
        this.objectMapper = objectMapper;
        this.parsePool = parsePool;
        this.parseTimeout = parseTimeout;
    }

    public UploadedProfile parse(byte[] file) {
        UUID ownerId = ownerResolver.currentOwnerId();
        Future<UploadedProfile> future;
        try {
            future = parsePool.submit(() -> doParse(file, ownerId));
        } catch (RejectedExecutionException e) {
            throw new ResumeRejectedException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Resume parsing is busy. Please try again shortly.");
        }
        try {
            return future.get(parseTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new ResumeRejectedException(HttpStatus.SERVICE_UNAVAILABLE,
                    "The resume took too long to parse. Please try a smaller file.");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException("The resume could not be parsed.", cause);
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new ResumeRejectedException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Resume parsing was interrupted.");
        }
    }

    private UploadedProfile doParse(byte[] file, UUID ownerId) {
        String raw = extractor.extractRaw(file);
        Contact contact = contactExtractor.extract(raw);
        ProfileParser.ParsedProfile parsed = parser.parseWithSource(raw, contact);
        Profile profile = parsed.profile();
        CandidateProfile entity = new CandidateProfile(UUID.randomUUID(), ownerId, toJson(profile));
        repository.save(entity);
        return new UploadedProfile(entity.getId(), profile, parsed.source());
    }

    /** Available AI providers in try order, for the upload progress steps. No keys leave the server. */
    public AiStatus aiStatus() {
        List<AiStatus.ProviderInfo> providers = parser.aiProviders().stream()
                .filter(AiProvider::isAvailable)
                .map(p -> new AiStatus.ProviderInfo(p.name(), p.models()))
                .toList();
        return new AiStatus(!providers.isEmpty(), providers, parser.currentAiAttempt());
    }

    private String toJson(Profile profile) {
        try {
            return objectMapper.writeValueAsString(profile);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("The profile could not be stored.", e);
        }
    }
}
