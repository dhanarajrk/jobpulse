package com.jobpulse.notify;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.jobpulse.common.dto.ProfileDto;
import com.jobpulse.common.dto.SkillDto;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

class JobApplicationServiceTest {

    private final UUID owner = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private final UUID profileId = UUID.randomUUID();
    private final Map<UUID, JobApplication> store = new LinkedHashMap<>();
    private JobApplicationService service;

    private CreateJobApplicationRequest request(String jobId, String title) {
        return new CreateJobApplicationRequest(jobId, title, "Acme", "Pune",
                "https://acme.example/" + jobId, "greenhouse", profileId);
    }

    @BeforeEach
    void setUp() {
        JobApplicationRepository applications = mock(JobApplicationRepository.class);
        ProfileClient profiles = mock(ProfileClient.class);
        when(profiles.fetch(profileId)).thenReturn(new ProfileDto("Test User", 24, false,
                List.of("Java Developer"), List.of(new SkillDto("Java", "language", "advanced", "x")),
                "IN", "Maharashtra", List.of("Pune"), List.of()));
        when(applications.save(any())).thenAnswer(inv -> {
            JobApplication a = inv.getArgument(0);
            store.put(a.getId(), a);
            return a;
        });
        when(applications.findById(any())).thenAnswer(inv -> Optional.ofNullable(store.get(inv.getArgument(0))));
        doAnswer(inv -> {
            store.remove(((JobApplication) inv.getArgument(0)).getId());
            return null;
        }).when(applications).delete(any());
        when(applications.findByOwnerIdAndJobId(eq(owner), any())).thenAnswer(inv -> store.values().stream()
                .filter(a -> a.getOwnerId().equals(owner) && a.getJobId().equals(inv.getArgument(1)))
                .findFirst());
        when(applications.findByOwnerIdOrderByCreatedAtDesc(eq(owner), any(Pageable.class))).thenAnswer(inv -> {
            Pageable pageable = inv.getArgument(1);
            List<JobApplication> mine = new ArrayList<>(store.values().stream()
                    .filter(a -> a.getOwnerId().equals(owner)).toList());
            java.util.Collections.reverse(mine);
            int from = Math.min(mine.size(), pageable.getPageNumber() * pageable.getPageSize());
            int to = Math.min(mine.size(), from + pageable.getPageSize());
            return new PageImpl<>(mine.subList(from, to), pageable, mine.size());
        });
        service = new JobApplicationService(applications, profiles, () -> owner);
    }

    @Test
    void createDefaultsToWaitingForReplyWithResumeLabel() {
        var view = service.create(request("job-1", "Java Developer"));
        assertEquals(ApplicationStatus.WAITING_FOR_REPLY.name(), view.status());
        assertEquals("Test User", view.profileLabel());
        assertEquals("Acme", view.company());
        assertEquals(1, store.size());
    }

    @Test
    void createIsIdempotentForTheSameJob() {
        var first = service.create(request("job-1", "Java Developer"));
        var again = service.create(request("job-1", "Java Developer Again"));
        assertEquals(first.id(), again.id());
        assertEquals(1, store.size());
    }

    @Test
    void createRejectsBlankTitleAndMissingProfile() {
        assertThrows(JobApplicationValidationException.class, () -> service.create(request("job-1", " ")));
        assertThrows(JobApplicationValidationException.class, () -> service.create(
                new CreateJobApplicationRequest("job-1", "Java Developer", null, null, null, null, null)));
    }

    @Test
    void updateStatusChangesMineRejectsOthersAndBadStatus() {
        var view = service.create(request("job-1", "Java Developer"));
        var updated = service.updateStatusMine(view.id(), new UpdateJobApplicationRequest("INTERVIEWING"));
        assertEquals("INTERVIEWING", updated.status());
        assertThrows(JobApplicationValidationException.class,
                () -> service.updateStatusMine(view.id(), new UpdateJobApplicationRequest("HIRED")));

        JobApplication theirs = new JobApplication(UUID.randomUUID(), other, "job-9", "Theirs",
                "OtherCo", "Delhi", null, "lever", profileId, "Other User", ApplicationStatus.WAITING_FOR_REPLY);
        store.put(theirs.getId(), theirs);
        assertThrows(JobApplicationNotFoundException.class,
                () -> service.updateStatusMine(theirs.getId(), new UpdateJobApplicationRequest("SELECTED")));
    }

    @Test
    void listMinePaginatesNewestFirst() {
        service.create(request("job-1", "First"));
        service.create(request("job-2", "Second"));
        service.create(request("job-3", "Third"));

        var page0 = service.listMine(0, 2);
        assertEquals(2, page0.items().size());
        assertEquals(3, page0.totalElements());
        assertEquals(2, page0.totalPages());
        assertEquals("Third", page0.items().get(0).title());

        var page1 = service.listMine(1, 2);
        assertEquals(1, page1.items().size());
        assertEquals("First", page1.items().get(0).title());
    }

    @Test
    void deleteMineRemovesMineAndRejectsOthers() {
        var view = service.create(request("job-1", "Java Developer"));
        service.deleteMine(view.id());
        assertEquals(0, store.size());

        JobApplication theirs = new JobApplication(UUID.randomUUID(), other, "job-9", "Theirs",
                "OtherCo", "Delhi", null, "lever", profileId, "Other User", ApplicationStatus.WAITING_FOR_REPLY);
        store.put(theirs.getId(), theirs);
        assertThrows(JobApplicationNotFoundException.class, () -> service.deleteMine(theirs.getId()));
        assertEquals(1, store.size());
        assertThrows(JobApplicationNotFoundException.class, () -> service.deleteMine(UUID.randomUUID()));
    }
}
