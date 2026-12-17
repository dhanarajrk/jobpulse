package com.jobpulse.jobs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jobpulse.common.OwnerResolver;
import com.jobpulse.common.dto.InternalSearchRequest;
import com.jobpulse.common.dto.ProfileDto;
import com.jobpulse.common.dto.SkillDto;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class InternalSearchControllerTest {

    @Test
    void digestSearchExcludesAdzunaToProtectItsQuota() {
        JobSearchService jobs = mock(JobSearchService.class);
        when(jobs.search(any())).thenReturn(List.of());
        InternalSearchController controller = new InternalSearchController(
                jobs, mock(ScoringClient.class), mock(SearchService.class), mock(OwnerResolver.class));
        ProfileDto profile = new ProfileDto("Dev", 12, false, List.of("Software Engineer"),
                List.of(new SkillDto("Java", null, "intermediate", null)), "IN", "Karnataka",
                List.of("Bengaluru"), List.of());

        controller.run(new InternalSearchRequest(profile, "IN", "Karnataka",
                List.of("Bengaluru"), "STATE", false, false, false));

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(jobs).search(captor.capture());
        assertThat(captor.getValue().sources())
                .containsExactlyInAnyOrder("greenhouse", "lever", "ashby", "jsearch")
                .doesNotContain("adzuna");
        assertThat(captor.getValue().maxAgeDays()).isEqualTo(1);
    }
}
