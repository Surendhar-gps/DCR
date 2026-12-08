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

// A solution posted under a question, by name or anonymously.
@Entity
@Table(name = "answers")
public class Answer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "question_id", nullable = false)
    private Long questionId;

    @Column(name = "author_id", nullable = false)
    private Long authorId;

    @Column(nullable = false, length = 4000)
    private String body;

    @Column(nullable = false)
    private boolean anonymous;

    // Credits earned for this solution (0 for anonymous solutions).
    // Nullable on purpose: answers posted before this feature count as 0.
    @Column(name = "credits_earned", precision = 8, scale = 2)
    private BigDecimal creditsEarned = BigDecimal.ZERO;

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

    public Long getAuthorId() { return authorId; }

    public void setAuthorId(Long authorId) { this.authorId = authorId; }

    public String getBody() { return body; }

    public void setBody(String body) { this.body = body; }

    public boolean isAnonymous() { return anonymous; }

    public void setAnonymous(boolean anonymous) { this.anonymous = anonymous; }

    public BigDecimal getCreditsEarned() {
        return creditsEarned == null ? BigDecimal.ZERO : creditsEarned;
    }

    public void setCreditsEarned(BigDecimal creditsEarned) { this.creditsEarned = creditsEarned; }

    public LocalDateTime getCreatedAt() { return createdAt; }
}