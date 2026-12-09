package com.jobpulse.resume;

import java.util.UUID;

/** Response of {@code POST /api/resumes}. */
public record UploadedProfile(UUID profileId, Profile profile) {
}
