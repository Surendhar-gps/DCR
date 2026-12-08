package com.brainora.brainora.repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.brainora.brainora.entity.Reminder;

public interface ReminderRepository extends JpaRepository<Reminder, Long> {
    List<Reminder> findByUserIdOrderByNextTriggerAtAscCreatedAtDesc(Long userId);
    Optional<Reminder> findByIdAndUserId(Long id, Long userId);
    List<Reminder> findByActiveTrueAndNextTriggerAtLessThanEqual(LocalDateTime now);
}
