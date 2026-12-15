package com.jobpulse.resume;

import java.util.UUID;

/** Response of {@code POST /api/resumes}. parsedBy names the AI provider/model that answered, or the rule-based parser. */
public record UploadedProfile(UUID profileId, Profile profile, String parsedBy) {
}
