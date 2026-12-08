package com.brainora.brainora.entity;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

// One row = one student opened one resource for the first time.
// free = used one of the free accesses, otherwise cost credits were spent.
// Opening the same resource again does not create another row.
@Entity
@Table(
    name = "resource_accesses",
    uniqueConstraints = @UniqueConstraint(
        name = "uk_access_resource_user",
        columnNames = {"resource_id", "user_id"}
    )
)
public class ResourceAccess {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "resource_id", nullable = false)
    private Long resourceId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "free_access", nullable = false)
    private boolean free;

    @Column(name = "cost", nullable = false, precision = 8, scale = 2)
    private BigDecimal cost = BigDecimal.ZERO;

    @Column(name = "accessed_at", nullable = false)
    private LocalDateTime accessedAt;

    @PrePersist
    void onCreate() {
        if (accessedAt == null) {
            accessedAt = LocalDateTime.now();
        }
    }

    public Long getId() { return id; }

    public Long getResourceId() { return resourceId; }

    public void setResourceId(Long resourceId) { this.resourceId = resourceId; }

    public Long getUserId() { return userId; }

    public void setUserId(Long userId) { this.userId = userId; }

    public boolean isFree() { return free; }

    public void setFree(boolean free) { this.free = free; }

    public BigDecimal getCost() { return cost == null ? BigDecimal.ZERO : cost; }

    public void setCost(BigDecimal cost) { this.cost = cost; }

    public LocalDateTime getAccessedAt() { return accessedAt; }
}
