package com.brainora.brainora.dto;

import java.time.LocalDateTime;

public class ResourceResponse {

    private Long id;
    private String title;
    private String originalFilename;
    private String contentType;
    private long fileSize;
    private String department;
    private String type;
    private String semester;
    private String subject;
    private String description;
    private String uploaderName;
    private String uploaderEmail;
    private String uploaderAvatarUrl;
    private LocalDateTime uploadedAt;

    // false when the file is missing on the server ("Resource unavailable")
    private boolean available = true;

    public ResourceResponse() {
    }

    public ResourceResponse(
            Long id,
            String title,
            String originalFilename,
            String contentType,
            long fileSize,
            String department,
            String type,
            String semester,
            String subject,
            String description,
            String uploaderName,
            String uploaderEmail,
            LocalDateTime uploadedAt
    ) {
        this.id = id;
        this.title = title;
        this.originalFilename = originalFilename;
        this.contentType = contentType;
        this.fileSize = fileSize;
        this.department = department;
        this.type = type;
        this.semester = semester;
        this.subject = subject;
        this.description = description;
        this.uploaderName = uploaderName;
        this.uploaderEmail = uploaderEmail;
        this.uploadedAt = uploadedAt;
    }

    public Long getId() { return id; }
    public String getTitle() { return title; }
    public String getOriginalFilename() { return originalFilename; }
    public String getContentType() { return contentType; }
    public long getFileSize() { return fileSize; }
    public String getDepartment() { return department; }
    public String getType() { return type; }
    public String getSemester() { return semester; }
    public String getSubject() { return subject; }
    public String getDescription() { return description; }
    public String getUploaderName() { return uploaderName; }
    public String getUploaderEmail() { return uploaderEmail; }
    public String getUploaderAvatarUrl() { return uploaderAvatarUrl; }
    public void setUploaderAvatarUrl(String uploaderAvatarUrl) { this.uploaderAvatarUrl = uploaderAvatarUrl; }
    public LocalDateTime getUploadedAt() { return uploadedAt; }
    public boolean isAvailable() { return available; }

    public void setAvailable(boolean available) { this.available = available; }
}