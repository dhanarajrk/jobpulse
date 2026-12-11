package com.jobpulse.resume;

import com.jobpulse.common.Locations;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jobpulse.common.OwnerResolver;
import com.jobpulse.common.skills.SkillCatalog;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads and writes stored profiles, with the owner check and canonical skill names. */
@Service
public class ProfileService {

    private final CandidateProfileRepository repository;
    private final OwnerResolver ownerResolver;
    private final SkillCatalog skillCatalog;
    private final Locations locations;
    private final ObjectMapper objectMapper;

    public ProfileService(
            CandidateProfileRepository repository,
            OwnerResolver ownerResolver,
            SkillCatalog skillCatalog,
            Locations locations,
            ObjectMapper objectMapper) {
        this.repository = repository;
        this.ownerResolver = ownerResolver;
        this.skillCatalog = skillCatalog;
        this.locations = locations;
        this.objectMapper = objectMapper;
    }

    public Profile find(UUID id) {
        return read(owned(id));
    }

    public Profile update(UUID id, Profile profile) {
        CandidateProfile entity = owned(id);
        Profile normalized = normalize(profile);
        entity.updateProfileJson(write(normalized));
        repository.save(entity);
        return normalized;
    }

    @Transactional
    public void deleteAllForCurrentUser() {
        deleteAllForUser(ownerResolver.currentOwnerId());
    }

    /** Purge triggered by the user.deleted event; owner comes from the event, not a request. */
    @Transactional
    public void deleteAllForUser(UUID ownerId) {
        repository.deleteByOwnerId(ownerId);
    }

    private CandidateProfile owned(UUID id) {
        return repository.findById(id)
                .filter(entity -> entity.getOwnerId().equals(ownerResolver.currentOwnerId()))
                .orElseThrow(() -> new ProfileNotFoundException(id));
    }

    private Profile normalize(Profile profile) {
        String country = profile.country() == null ? null : profile.country().strip().toUpperCase(Locale.ROOT);
        if (country != null && !locations.isCountry(country)) {
            throw new ProfileValidationException("Unknown country code: " + country);
        }
        List<Skill> skills = profile.skills().stream().map(this::canonicalSkill).toList();
        return new Profile(profile.fullName(), profile.contact(), profile.headline(),
                profile.totalExperienceMonths(), profile.isFresher(), profile.targetTitles(), skills,
                profile.education(), profile.projects(), profile.workHistory(), country, profile.state(),
                profile.preferredLocations(), profile.searchKeywords());
    }

    /** Known skills get their dictionary name and category; a user-invented skill is kept as typed. */
    private Skill canonicalSkill(Skill skill) {
        return skillCatalog.find(skill.name())
                .map(entry -> new Skill(entry.name(), entry.category(), skill.level(), skill.evidence()))
                .orElseGet(() -> new Skill(skill.name().strip(), skill.category(), skill.level(), skill.evidence()));
    }

    private Profile read(CandidateProfile entity) {
        try {
            return objectMapper.readValue(entity.getProfileJson(), Profile.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("The stored profile could not be read.", e);
        }
    }

    private String write(Profile profile) {
        try {
            return objectMapper.writeValueAsString(profile);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("The profile could not be stored.", e);
        }
    }
}
