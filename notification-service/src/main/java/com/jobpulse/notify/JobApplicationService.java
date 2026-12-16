package com.jobpulse.notify;

import com.jobpulse.common.OwnerResolver;
import com.jobpulse.common.dto.ProfileDto;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class JobApplicationService {

    private final JobApplicationRepository applications;
    private final ProfileClient profiles;
    private final OwnerResolver ownerResolver;

    public JobApplicationService(JobApplicationRepository applications, ProfileClient profiles,
            OwnerResolver ownerResolver) {
        this.applications = applications;
        this.profiles = profiles;
        this.ownerResolver = ownerResolver;
    }

    /** Idempotent per owner + job: marking the same job again returns the existing row. */
    public JobApplicationView create(CreateJobApplicationRequest req) {
        if (req.jobId() == null || req.jobId().isBlank()) {
            throw new JobApplicationValidationException("jobId is required.");
        }
        if (req.title() == null || req.title().isBlank()) {
            throw new JobApplicationValidationException("Job title is required.");
        }
        if (req.profileId() == null) {
            throw new JobApplicationValidationException("profileId is required.");
        }
        UUID owner = ownerResolver.currentOwnerId();
        var existing = applications.findByOwnerIdAndJobId(owner, req.jobId());
        if (existing.isPresent()) {
            return view(existing.get());
        }
        ProfileDto profile = profiles.fetch(req.profileId());
        String label = profile.fullName() == null || profile.fullName().isBlank()
                ? "Saved resume" : profile.fullName().trim();
        JobApplication application = new JobApplication(UUID.randomUUID(), owner, req.jobId(), req.title().trim(),
                req.company(), req.location(), req.applyUrl(), req.source(), req.profileId(), label,
                ApplicationStatus.WAITING_FOR_REPLY);
        return view(applications.save(application));
    }

    public ApplicationPageView listMine(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(50, Math.max(1, size));
        Page<JobApplication> result = applications.findByOwnerIdOrderByCreatedAtDesc(ownerResolver.currentOwnerId(),
                PageRequest.of(safePage, safeSize));
        return new ApplicationPageView(result.getContent().stream().map(this::view).toList(),
                result.getNumber(), result.getSize(), result.getTotalElements(), result.getTotalPages());
    }

    public JobApplicationView updateStatusMine(UUID id, UpdateJobApplicationRequest req) {
        JobApplication application = owned(id);
        application.setStatus(parseStatus(req == null ? null : req.status()));
        return view(applications.save(application));
    }

    public void deleteMine(UUID id) {
        applications.delete(owned(id));
    }

    @Transactional
    public void deleteAllForUser(UUID owner) {
        applications.deleteByOwnerId(owner);
    }

    private JobApplication owned(UUID id) {
        JobApplication application = applications.findById(id)
                .orElseThrow(() -> new JobApplicationNotFoundException(id));
        if (!application.getOwnerId().equals(ownerResolver.currentOwnerId())) {
            throw new JobApplicationNotFoundException(id);
        }
        return application;
    }

    static ApplicationStatus parseStatus(String status) {
        if (status == null || status.isBlank()) {
            throw new JobApplicationValidationException(
                    "status must be one of WAITING_FOR_REPLY, INTERVIEWING, SELECTED, NOT_SELECTED.");
        }
        try {
            return ApplicationStatus.valueOf(status.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new JobApplicationValidationException(
                    "status must be one of WAITING_FOR_REPLY, INTERVIEWING, SELECTED, NOT_SELECTED.");
        }
    }

    private JobApplicationView view(JobApplication application) {
        return new JobApplicationView(application.getId(), application.getJobId(), application.getTitle(),
                application.getCompany(), application.getLocation(), application.getApplyUrl(), application.getSource(),
                application.getProfileId(), application.getProfileLabel(),
                application.getStatus() == null ? null : application.getStatus().name(),
                application.getCreatedAt(), application.getUpdatedAt());
    }

    public record JobApplicationView(UUID id, String jobId, String title, String company, String location,
            String applyUrl, String source, UUID profileId, String profileLabel, String status,
            java.time.Instant createdAt, java.time.Instant updatedAt) {
    }

    public record ApplicationPageView(List<JobApplicationView> items, int page, int size, long totalElements,
            int totalPages) {
    }
}
