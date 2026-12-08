package com.brainora.brainora.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.brainora.brainora.entity.Contribution;
import com.brainora.brainora.entity.User;
import com.brainora.brainora.enums.ContributionStatus;
import com.brainora.brainora.enums.ContributionType;
import com.brainora.brainora.repository.ContributionRepository;

@Service
public class ContributionService {

    private final ContributionRepository contributionRepository;

    public ContributionService(ContributionRepository contributionRepository) {
        this.contributionRepository = contributionRepository;
    }

    /**
     * Records a student's contribution to a resource and awards credits.
     *
     * Returns the new contribution, or Optional.empty() if this student
     * already contributed to this resource (no second reward).
     */
    @Transactional
    public Optional<Contribution> recordContributionIfAbsent(
            Long resourceId,
            User student,
            ContributionType type) {

        if (resourceId == null || resourceId <= 0) {
            throw new IllegalArgumentException("Invalid resource ID");
        }

        if (student == null || student.getId() == null) {
            throw new IllegalArgumentException("Invalid student");
        }

        if (type == null) {
            throw new IllegalArgumentException("Contribution type is required");
        }

        if (contributionRepository.existsByResourceIdAndStudent_Id(
                resourceId, student.getId())) {
            return Optional.empty();
        }

        // Which upload of this file is this? The original uploader counts as #1.
        int uploadNumber;

        if (type == ContributionType.ORIGINAL) {
            uploadNumber = 1;
        } else {
            long existing = contributionRepository.countByResourceId(resourceId);
            uploadNumber = (int) Math.max(existing, 1) + 1;
        }

        Contribution contribution = new Contribution();
        contribution.setResourceId(resourceId);
        contribution.setStudent(student);
        contribution.setContributionType(type);
        contribution.setStatus(ContributionStatus.PENDING);
        contribution.setCreditsEarned(CreditPolicy.creditsForUpload(uploadNumber));

        return Optional.of(contributionRepository.save(contribution));
    }

    public long getContributorCount(Long resourceId) {
        return contributionRepository.countByResourceId(resourceId);
    }

    // Sum of all credits earned by one student
    @Transactional(readOnly = true)
    public BigDecimal getTotalCredits(String email) {
        return contributionRepository
                .findByStudent_EmailOrderByContributedAtDesc(email)
                .stream()
                .map(Contribution::getCreditsEarned)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }

    @Transactional(readOnly = true)
    public List<Contribution> getContributionsForStudent(String email) {
        return contributionRepository.findByStudent_EmailOrderByContributedAtDesc(email);
    }

    // When a resource is deleted, the credits earned from it are removed too.
    @Transactional
    public void deleteByResourceId(Long resourceId) {
        contributionRepository.deleteByResourceId(resourceId);
    }

    // Removes only one student's contribution (and its credits) from a
    // resource. Used when a student deletes a duplicate upload: the file
    // itself stays because it belongs to the original uploader.
    // Returns false if this student has no contribution to the resource.
    @Transactional
    public boolean deleteStudentContribution(Long resourceId, String email) {

        Optional<Contribution> contribution =
                contributionRepository.findByResourceIdAndStudent_Email(
                        resourceId, email);

        if (contribution.isEmpty()) {
            return false;
        }

        contributionRepository.delete(contribution.get());

        return true;
    }
}