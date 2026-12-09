package com.brainora.brainora.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.brainora.brainora.entity.ReminderDelivery;

public interface ReminderDeliveryRepository extends JpaRepository<ReminderDelivery, Long> {
    List<ReminderDelivery> findByReminderIdInOrderByOccurrenceNumberAscIdAsc(List<Long> reminderIds);
    List<ReminderDelivery> findByReminderIdOrderByOccurrenceNumberAscIdAsc(Long reminderId);
    Optional<ReminderDelivery> findByReminderIdAndOccurrenceNumberAndChannel(Long reminderId, int occurrenceNumber, String channel);
    Optional<ReminderDelivery> findByIdAndUserId(Long id, Long userId);
    void deleteByReminderId(Long reminderId);
}
