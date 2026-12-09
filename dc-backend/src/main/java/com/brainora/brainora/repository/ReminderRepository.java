package com.brainora.brainora.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.brainora.brainora.entity.Reminder;

public interface ReminderRepository extends JpaRepository<Reminder, Long> {
    List<Reminder> findByUserIdOrderByNextTriggerAtAscCreatedAtDesc(Long userId);
    List<Reminder> findByUserIdOrderByActiveDescNextTriggerAtAscCreatedAtDesc(Long userId);
    Optional<Reminder> findByIdAndUserId(Long id, Long userId);
    List<Reminder> findByActiveTrueAndNextTriggerAtLessThanEqual(LocalDateTime now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Reminder r
               SET r.sentCount = :newSentCount,
                   r.lastSentAt = :now,
                   r.active = :nextActive,
                   r.status = :nextStatus,
                   r.nextTriggerAt = :nextTriggerAt
             WHERE r.id = :id
               AND r.active = true
               AND (r.status IS NULL OR r.status = 'ACTIVE')
               AND r.sentCount = :expectedSentCount
            """)
    int claimOccurrence(
            @Param("id") Long id,
            @Param("expectedSentCount") int expectedSentCount,
            @Param("newSentCount") int newSentCount,
            @Param("now") LocalDateTime now,
            @Param("nextActive") boolean nextActive,
            @Param("nextStatus") String nextStatus,
            @Param("nextTriggerAt") LocalDateTime nextTriggerAt
    );
}
