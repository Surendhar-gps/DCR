package com.brainora.brainora.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

// A PDF attached to a question OR to an answer on the "Time for Solving" board.
// Exactly one of questionId / answerId is set. The bytes are kept in the
// database (like resource files), so nothing extra is needed on the server.
@Entity
@Table(name = "question_attachments")
public class QuestionAttachment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "question_id")
    private Long questionId;

    @Column(name = "answer_id")
    private Long answerId;

    @Column(nullable = false, length = 255)
    private String filename;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(nullable = false, length = 16777216)
    private byte[] data;

    // SHA-256 of the file bytes (duplicate check)
    @Column(name = "file_hash", length = 64)
    private String fileHash;

    // SHA-256 of the text inside the PDF; null when it has no readable text
    @Column(name = "text_hash", length = 64)
    private String textHash;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }

    public Long getId() { return id; }

    public Long getQuestionId() { return questionId; }

    public void setQuestionId(Long questionId) { this.questionId = questionId; }

    public Long getAnswerId() { return answerId; }

    public void setAnswerId(Long answerId) { this.answerId = answerId; }

    public String getFilename() { return filename; }

    public void setFilename(String filename) { this.filename = filename; }

    public long getSizeBytes() { return sizeBytes; }

    public void setSizeBytes(long sizeBytes) { this.sizeBytes = sizeBytes; }

    public byte[] getData() { return data; }

    public void setData(byte[] data) { this.data = data; }

    public String getFileHash() { return fileHash; }

    public void setFileHash(String fileHash) { this.fileHash = fileHash; }

    public String getTextHash() { return textHash; }

    public void setTextHash(String textHash) { this.textHash = textHash; }

    public LocalDateTime getCreatedAt() { return createdAt; }
}
