package com.jobpulse.resume;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.OwnerResolver;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Upload pipeline: raw text, contact from raw, PII strip, parse, store. */
@Service
public class ResumeService {

    private final ResumeTextExtractor extractor;
    private final ContactExtractor contactExtractor;
    private final PiiStripper piiStripper;
    private final RuleBasedProfileParser parser;
    private final CandidateProfileRepository repository;
    private final OwnerResolver ownerResolver;
    private final ObjectMapper objectMapper;

    public ResumeService(
            ResumeTextExtractor extractor,
            ContactExtractor contactExtractor,
            PiiStripper piiStripper,
            RuleBasedProfileParser parser,
            CandidateProfileRepository repository,
            OwnerResolver ownerResolver,
            ObjectMapper objectMapper) {
        this.extractor = extractor;
        this.contactExtractor = contactExtractor;
        this.piiStripper = piiStripper;
        this.parser = parser;
        this.repository = repository;
        this.ownerResolver = ownerResolver;
        this.objectMapper = objectMapper;
    }

    public UploadedProfile parse(byte[] file) {
        String raw = extractor.extractRaw(file);
        Contact contact = contactExtractor.extract(raw);
        Profile profile = parser.parse(piiStripper.strip(raw), contact);
        CandidateProfile entity = new CandidateProfile(UUID.randomUUID(), ownerResolver.currentOwnerId(),
                toJson(profile));
        repository.save(entity);
        return new UploadedProfile(entity.getId(), profile);
    }

    private String toJson(Profile profile) {
        try {
            return objectMapper.writeValueAsString(profile);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("The profile could not be stored.", e);
        }
    }
}
