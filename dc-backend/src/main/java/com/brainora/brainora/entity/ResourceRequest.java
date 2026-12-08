package com.brainora.brainora.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

// "I need this resource, but its file is unavailable."
// One student can request the same resource only once.
@Entity
@Table(
    name = "resource_requests",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_request_resource_user",
        columnNames = {"resource_id", "requester_id"}
    )
)
public class ResourceRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "resource_id", nullable = false)
    private Long resourceId;

    @Column(name = "requester_id", nullable = false)
    private Long requesterId;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }

    public Long getId() { return id; }

    public Long getResourceId() { return resourceId; }

    public void setResourceId(Long resourceId) { this.resourceId = resourceId; }

    public Long getRequesterId() { return requesterId; }

    public void setRequesterId(Long requesterId) { this.requesterId = requesterId; }

    public LocalDateTime getCreatedAt() { return createdAt; }
}
