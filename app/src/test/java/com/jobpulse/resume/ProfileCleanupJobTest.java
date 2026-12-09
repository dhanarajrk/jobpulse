package com.jobpulse.resume;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class ProfileCleanupJobTest {

    private final CandidateProfileRepository repository = mock(CandidateProfileRepository.class);
    private final ProfileCleanupJob job = new ProfileCleanupJob(repository);

    @Test
    void deletesProfilesOlderThanTwentyFourHours() {
        Instant before = Instant.now().minus(Duration.ofHours(24));

        job.deleteExpiredProfiles();

        ArgumentCaptor<Instant> cutoff = ArgumentCaptor.forClass(Instant.class);
        verify(repository).deleteByCreatedAtBefore(cutoff.capture());
        assertThat(cutoff.getValue()).isBetween(before.minusSeconds(5), before.plusSeconds(5));
    }
}
