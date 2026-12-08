package com.brainora.brainora.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.brainora.brainora.enums.ContributionStatus;
import com.brainora.brainora.enums.ContributionType;

import jakarta.persistence.*;

@Entity
@Table(
    name = "contributions",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_resource_student_type",
            columnNames = {
                "resource_id",
                "student_id",
                "contribution_type"
            }
        )
    }
)
public class Contribution {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "resource_id", nullable = false)
    private Long resourceId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "student_id", nullable = false)
    private User student;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ContributionType contributionType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ContributionStatus status = ContributionStatus.PENDING;

    @Column(nullable = false)
    private LocalDateTime contributedAt;

    // Credits this student earned for this upload. Nullable on purpose:
    // old rows (made before the credit system) are treated as 0.
    @Column(name = "credits_earned", precision = 8, scale = 2)
    private BigDecimal creditsEarned = BigDecimal.ZERO;

    @PrePersist
    public void beforeSave() {
        if (contributedAt == null) {
            contributedAt = LocalDateTime.now();
        }
    }

    public Long getId() {
        return id;
    }

    public Long getResourceId() {
        return resourceId;
    }

    public void setResourceId(Long resourceId) {
        this.resourceId = resourceId;
    }

    public User getStudent() {
        return student;
    }

    public void setStudent(User student) {
        this.student = student;
    }

    public ContributionType getContributionType() {
        return contributionType;
    }

    public void setContributionType(
            ContributionType contributionType) {
        this.contributionType = contributionType;
    }

    public ContributionStatus getStatus() {
        return status;
    }

    public void setStatus(ContributionStatus status) {
        this.status = status;
    }

    public LocalDateTime getContributedAt() {
        return contributedAt;
    }

    public void setContributedAt(LocalDateTime contributedAt) {
        this.contributedAt = contributedAt;
    }

    public BigDecimal getCreditsEarned() {
        return creditsEarned == null ? BigDecimal.ZERO : creditsEarned;
    }

    public void setCreditsEarned(BigDecimal creditsEarned) {
        this.creditsEarned = creditsEarned;
    }
}