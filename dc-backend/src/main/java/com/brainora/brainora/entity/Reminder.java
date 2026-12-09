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

@Entity
@Table(name = "reminders")
public class Reminder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(length = 1000)
    private String notes;

    @Column(name = "tagged_resource_ids", length = 500)
    private String taggedResourceIds;

    @Column(name = "remind_at", nullable = false)
    private LocalDateTime remindAt;

    @Column(name = "next_trigger_at", nullable = false)
    private LocalDateTime nextTriggerAt;

    @Column(name = "repeat_count", nullable = false)
    private int repeatCount = 1;

    @Column(name = "sent_count", nullable = false)
    private int sentCount = 0;

    @Column(name = "interval_minutes", nullable = false)
    private int intervalMinutes = 15;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "last_sent_at")
    private LocalDateTime lastSentAt;

    @Column(name = "timezone", length = 80)
    private String timezone = "Asia/Kolkata";

    @Column(name = "status", length = 24)
    private String status = "ACTIVE";

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "frontend_url", length = 300)
    private String frontendUrl;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now(ZoneOffset.UTC);
        }
        if (timezone == null || timezone.isBlank()) {
            timezone = "Asia/Kolkata";
        }
        if (status == null || status.isBlank()) {
            status = active ? "ACTIVE" : "EXPIRED";
        }
    }

    public Long getId() { return id; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public String getTaggedResourceIds() { return taggedResourceIds; }
    public void setTaggedResourceIds(String taggedResourceIds) { this.taggedResourceIds = taggedResourceIds; }
    public LocalDateTime getRemindAt() { return remindAt; }
    public void setRemindAt(LocalDateTime remindAt) { this.remindAt = remindAt; }
    public LocalDateTime getNextTriggerAt() { return nextTriggerAt; }
    public void setNextTriggerAt(LocalDateTime nextTriggerAt) { this.nextTriggerAt = nextTriggerAt; }
    public int getRepeatCount() { return repeatCount; }
    public void setRepeatCount(int repeatCount) { this.repeatCount = repeatCount; }
    public int getSentCount() { return sentCount; }
    public void setSentCount(int sentCount) { this.sentCount = sentCount; }
    public int getIntervalMinutes() { return intervalMinutes; }
    public void setIntervalMinutes(int intervalMinutes) { this.intervalMinutes = intervalMinutes; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public LocalDateTime getLastSentAt() { return lastSentAt; }
    public void setLastSentAt(LocalDateTime lastSentAt) { this.lastSentAt = lastSentAt; }
    public String getTimezone() { return timezone; }
    public void setTimezone(String timezone) { this.timezone = timezone; }
    public String getStatus() {
        if (status != null && !status.isBlank()) return status;
        if (active) return "ACTIVE";
        return sentCount >= repeatCount ? "EXPIRED" : "CANCELLED";
    }
    public void setStatus(String status) { this.status = status; }
    public LocalDateTime getCompletedAt() { return completedAt; }
    public void setCompletedAt(LocalDateTime completedAt) { this.completedAt = completedAt; }
    public String getFrontendUrl() { return frontendUrl; }
    public void setFrontendUrl(String frontendUrl) { this.frontendUrl = frontendUrl; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}
