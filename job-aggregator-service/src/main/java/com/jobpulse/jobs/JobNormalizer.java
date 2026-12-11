package com.jobpulse.jobs;

import com.jobpulse.common.skills.SkillEntry;
import com.jobpulse.common.skills.SkillMatcher;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;

/** Turns a source-specific raw job into the normalized shape (spec 9.2). */
public class JobNormalizer {

    private final SkillMatcher skillMatcher;
    private final LocationResolver locationResolver;

    public JobNormalizer(SkillMatcher skillMatcher, LocationResolver locationResolver) {
        this.skillMatcher = skillMatcher;
        this.locationResolver = locationResolver;
    }

    public Job normalize(RawJob raw, String searchCountryCode) {
        String title = raw.title() == null ? "" : raw.title();
        String description = HtmlToText.toPlainText(raw.description());
        List<String> skills = skillMatcher.find(title + " " + description).stream()
                .map(SkillEntry::name)
                .toList();
        LocationResolver.Resolved place = locationResolver.resolve(raw.location(), searchCountryCode);

        return new Job(id(raw.source(), raw.sourceJobId()), raw.source(), title, raw.company(), raw.location(),
                place.country(), place.state(), place.city(), raw.remote() || JobSource.isRemote(raw.location()),
                raw.employmentType(), raw.experienceHint(), description, raw.applyUrl(), raw.postedAt(),
                Instant.now(), skills);
    }

    static String id(String source, String sourceJobId) {
        String value = (source == null ? "" : source) + (sourceJobId == null ? "" : sourceJobId);
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
