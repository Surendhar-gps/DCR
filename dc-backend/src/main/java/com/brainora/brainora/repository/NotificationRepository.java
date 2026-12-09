package com.brainora.brainora.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.brainora.brainora.entity.Notification;

@Repository
public interface NotificationRepository extends JpaRepository<Notification, Long> {

    List<Notification> findTop50ByUserIdOrderByCreatedAtDesc(Long userId);

    long countByUserIdAndSeenFalse(Long userId);

    List<Notification> findByUserIdAndSeenFalse(Long userId);

    List<Notification> findByUserIdAndReminderIdAndSeenFalse(Long userId, Long reminderId);

    Optional<Notification> findByIdAndUserId(Long id, Long userId);
}
