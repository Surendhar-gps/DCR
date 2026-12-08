
package com.brainora.brainora.dto;

import java.time.LocalDateTime;

import com.brainora.brainora.enums.ContributionStatus;
import com.brainora.brainora.enums.ContributionType;

public class ContributionResponse {

    private Long contributionId;

    private Long resourceId;

    private Long studentId;

    private String studentName;

    private ContributionType contributionType;

    private ContributionStatus status;

    private LocalDateTime contributedAt;

    public ContributionResponse() {
    }

    public ContributionResponse(
            Long contributionId,
            Long resourceId,
            Long studentId,
            String studentName,
            ContributionType contributionType,
            ContributionStatus status,
            LocalDateTime contributedAt) {

        this.contributionId = contributionId;
        this.resourceId = resourceId;
        this.studentId = studentId;
        this.studentName = studentName;
        this.contributionType = contributionType;
        this.status = status;
        this.contributedAt = contributedAt;
    }

    public Long getContributionId() {
        return contributionId;
    }

    public Long getResourceId() {
        return resourceId;
    }

    public Long getStudentId() {
        return studentId;
    }

    public String getStudentName() {
        return studentName;
    }

    public ContributionType getContributionType() {
        return contributionType;
    }

    public ContributionStatus getStatus() {
        return status;
    }

    public LocalDateTime getContributedAt() {
        return contributedAt;
    }
}
