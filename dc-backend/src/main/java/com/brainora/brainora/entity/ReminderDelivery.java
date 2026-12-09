package com.brainora.brainora.entity;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(
        name = "reminder_deliveries",
        uniqueConstraints = @UniqueConstraint(columnNames = {"reminder_id", "occurrence_number", "channel"})
)
public class ReminderDelivery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "reminder_id", nullable = false)
    private Long reminderId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "occurrence_number", nullable = false)
    private int occurrenceNumber;

    @Column(nullable = false, length = 20)
    private String channel; // IN_APP, EMAIL, PUSH

    @Column(nullable = false, length = 20)
    private String status = "PENDING"; // PENDING, SENT, FAILED, SKIPPED

    @Column(nullable = false)
    private int attempts = 0;

    @Column(length = 40)
    private String provider;

    @Column(length = 1000)
    private String lastError;

    @Column(name = "attempted_at")
    private LocalDateTime attemptedAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    void onCreate() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        if (updatedAt == null) updatedAt = now;
    }

    public Long getId() { return id; }
    public Long getReminderId() { return reminderId; }
    public void setReminderId(Long reminderId) { this.reminderId = reminderId; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public int getOccurrenceNumber() { return occurrenceNumber; }
    public void setOccurrenceNumber(int occurrenceNumber) { this.occurrenceNumber = occurrenceNumber; }
    public String getChannel() { return channel; }
    public void setChannel(String channel) { this.channel = channel; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public int getAttempts() { return attempts; }
    public void setAttempts(int attempts) { this.attempts = attempts; }
    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public String getLastError() { return lastError; }
    public void setLastError(String lastError) { this.lastError = lastError; }
    public LocalDateTime getAttemptedAt() { return attemptedAt; }
    public void setAttemptedAt(LocalDateTime attemptedAt) { this.attemptedAt = attemptedAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
