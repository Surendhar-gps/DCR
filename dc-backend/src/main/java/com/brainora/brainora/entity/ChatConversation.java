package com.brainora.brainora.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

@Entity
@Table(
        name = "chat_conversations",
        uniqueConstraints = @UniqueConstraint(columnNames = {"user_one_id", "user_two_id"})
)
public class ChatConversation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_one_id", nullable = false)
    private Long userOneId;

    @Column(name = "user_two_id", nullable = false)
    private Long userTwoId;

    @Column(name = "disappear_after_seconds")
    private Integer disappearAfterSeconds;

    @Column(name = "locked_by_user_one")
    private Boolean lockedByUserOne = false;

    @Column(name = "lock_pin_user_one", length = 120)
    private String lockPinUserOne;

    @Column(name = "locked_by_user_two")
    private Boolean lockedByUserTwo = false;

    @Column(name = "lock_pin_user_two", length = 120)
    private String lockPinUserTwo;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    @PreUpdate
    void touch() {
        updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public Long getUserOneId() { return userOneId; }
    public void setUserOneId(Long userOneId) { this.userOneId = userOneId; }
    public Long getUserTwoId() { return userTwoId; }
    public void setUserTwoId(Long userTwoId) { this.userTwoId = userTwoId; }
    public Integer getDisappearAfterSeconds() { return disappearAfterSeconds; }
    public void setDisappearAfterSeconds(Integer disappearAfterSeconds) { this.disappearAfterSeconds = disappearAfterSeconds; }
    public Boolean getLockedByUserOne() { return lockedByUserOne; }
    public void setLockedByUserOne(Boolean lockedByUserOne) { this.lockedByUserOne = lockedByUserOne; }
    public String getLockPinUserOne() { return lockPinUserOne; }
    public void setLockPinUserOne(String lockPinUserOne) { this.lockPinUserOne = lockPinUserOne; }
    public Boolean getLockedByUserTwo() { return lockedByUserTwo; }
    public void setLockedByUserTwo(Boolean lockedByUserTwo) { this.lockedByUserTwo = lockedByUserTwo; }
    public String getLockPinUserTwo() { return lockPinUserTwo; }
    public void setLockPinUserTwo(String lockPinUserTwo) { this.lockPinUserTwo = lockPinUserTwo; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
