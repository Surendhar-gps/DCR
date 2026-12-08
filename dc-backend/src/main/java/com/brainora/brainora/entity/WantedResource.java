package com.brainora.brainora.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

// "I searched for this and nothing was found. Does anyone have it?"
// Unlike ResourceRequest, this is not tied to an existing resource.
@Entity
@Table(name = "wanted_resources")
public class WantedResource {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "requester_id", nullable = false)
    private Long requesterId;

    @Column(nullable = false, length = 150)
    private String title;

    // lower-case, single-spaced title: used to stop the same student
    // sending the same request again and again
    @Column(name = "title_key", nullable = false, length = 150)
    private String titleKey;

    @Column(length = 120)
    private String department;

    @Column(length = 40)
    private String semester;

    @Column(length = 150)
    private String subject;

    @Column(length = 300)
    private String details;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }

    public Long getId() { return id; }

    public Long getRequesterId() { return requesterId; }

    public void setRequesterId(Long requesterId) { this.requesterId = requesterId; }

    public String getTitle() { return title; }

    public void setTitle(String title) { this.title = title; }

    public String getTitleKey() { return titleKey; }

    public void setTitleKey(String titleKey) { this.titleKey = titleKey; }

    public String getDepartment() { return department; }

    public void setDepartment(String department) { this.department = department; }

    public String getSemester() { return semester; }

    public void setSemester(String semester) { this.semester = semester; }

    public String getSubject() { return subject; }

    public void setSubject(String subject) { this.subject = subject; }

    public String getDetails() { return details; }

    public void setDetails(String details) { this.details = details; }

    public LocalDateTime getCreatedAt() { return createdAt; }
}
