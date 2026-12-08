package com.brainora.brainora.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.entity.Reminder;
import com.brainora.brainora.entity.StudyResource;
import com.brainora.brainora.entity.User;
import com.brainora.brainora.repository.ReminderRepository;
import com.brainora.brainora.repository.StudyResourceRepository;
import com.brainora.brainora.repository.UserRepository;

@Service
public class ReminderService {

    public record TaggedResourceView(Long id, String title, String originalFilename) {
    }

    public record ReminderView(
            Long id,
            String title,
            String notes,
            List<TaggedResourceView> taggedResources,
            LocalDateTime remindAt,
            LocalDateTime nextTriggerAt,
            int repeatCount,
            int sentCount,
            int intervalMinutes,
            boolean active,
            LocalDateTime lastSentAt,
            LocalDateTime createdAt
    ) {
    }

    private final ReminderRepository reminderRepository;
    private final UserRepository userRepository;
    private final StudyResourceRepository resourceRepository;
    private final NotificationService notificationService;
    private final EmailService emailService;

    public ReminderService(
            ReminderRepository reminderRepository,
            UserRepository userRepository,
            StudyResourceRepository resourceRepository,
            NotificationService notificationService,
            EmailService emailService
    ) {
        this.reminderRepository = reminderRepository;
        this.userRepository = userRepository;
        this.resourceRepository = resourceRepository;
        this.notificationService = notificationService;
        this.emailService = emailService;
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    @Transactional(readOnly = true)
    public List<ReminderView> list(String email) {
        User me = findUser(email);
        List<Reminder> items = reminderRepository.findByUserIdOrderByNextTriggerAtAscCreatedAtDesc(me.getId());
        Map<Long, TaggedResourceView> resourceMap = loadTaggedResources(items);
        return items.stream().map(r -> toView(r, resourceMap)).toList();
    }

    @Transactional
    public ReminderView create(
            String email,
            String title,
            String notes,
            LocalDateTime remindAt,
            Integer repeatCount,
            Integer intervalMinutes,
            List<Long> taggedResourceIds
    ) {
        User me = findUser(email);

        String cleanTitle = title == null ? "" : title.trim();
        if (cleanTitle.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reminder title is required");
        }
        if (remindAt == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reminder date and time is required");
        }

        int repeats = repeatCount == null ? 1 : Math.max(1, Math.min(repeatCount, 50));
        int interval = intervalMinutes == null ? 15 : Math.max(1, Math.min(intervalMinutes, 10080));

        Reminder r = new Reminder();
        r.setUserId(me.getId());
        r.setTitle(cleanTitle);
        r.setNotes(notes == null || notes.isBlank() ? null : notes.trim());
        r.setRemindAt(remindAt);
        r.setNextTriggerAt(remindAt);
        r.setRepeatCount(repeats);
        r.setSentCount(0);
        r.setIntervalMinutes(interval);
        r.setActive(true);

        if (taggedResourceIds != null && !taggedResourceIds.isEmpty()) {
            r.setTaggedResourceIds(taggedResourceIds.stream().filter(Objects::nonNull).distinct()
                    .map(String::valueOf).collect(Collectors.joining(",")));
        }

        Reminder saved = reminderRepository.save(r);
        return toView(saved, loadTaggedResources(List.of(saved)));
    }

    @Transactional
    public ReminderView update(
            String email,
            Long id,
            String title,
            String notes,
            LocalDateTime remindAt,
            Integer repeatCount,
            Integer intervalMinutes,
            List<Long> taggedResourceIds
    ) {
        User me = findUser(email);
        Reminder reminder = reminderRepository.findByIdAndUserId(id, me.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Reminder not found"));

        if (title != null && !title.isBlank()) {
            reminder.setTitle(title.trim());
        }
        if (notes != null) {
            reminder.setNotes(notes.isBlank() ? null : notes.trim());
        }
        if (remindAt != null) {
            reminder.setRemindAt(remindAt);
            reminder.setNextTriggerAt(remindAt);
            reminder.setSentCount(0);
            reminder.setActive(true);
        }
        if (repeatCount != null) {
            reminder.setRepeatCount(Math.max(1, Math.min(repeatCount, 50)));
            if (reminder.getSentCount() < reminder.getRepeatCount()) {
                reminder.setActive(true);
            }
        }
        if (intervalMinutes != null) {
            reminder.setIntervalMinutes(Math.max(1, Math.min(intervalMinutes, 10080)));
        }
        if (taggedResourceIds != null) {
            reminder.setTaggedResourceIds(taggedResourceIds.isEmpty()
                    ? null
                    : taggedResourceIds.stream().filter(Objects::nonNull).distinct()
                            .map(String::valueOf).collect(Collectors.joining(",")));
        }

        Reminder saved = reminderRepository.save(reminder);
        return toView(saved, loadTaggedResources(List.of(saved)));
    }

    @Transactional
    public void delete(String email, Long id) {
        User me = findUser(email);
        Reminder reminder = reminderRepository.findByIdAndUserId(id, me.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Reminder not found"));
        reminderRepository.delete(reminder);
    }

    @Scheduled(fixedDelay = 30000)
    @Transactional
    public void processDueReminders() {
        LocalDateTime now = LocalDateTime.now();
        List<Reminder> due = reminderRepository.findByActiveTrueAndNextTriggerAtLessThanEqual(now);
        if (due.isEmpty()) return;

        Map<Long, User> users = userRepository.findAllById(
                        due.stream().map(Reminder::getUserId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(User::getId, u -> u));

        for (Reminder r : due) {
            if (r.getSentCount() >= r.getRepeatCount()) {
                r.setActive(false);
                reminderRepository.save(r);
                continue;
            }

            int nextAttempt = r.getSentCount() + 1;
            User owner = users.get(r.getUserId());

            String msg = "Reminder (" + nextAttempt + "/" + r.getRepeatCount() + "): " + r.getTitle();
            if (r.getNotes() != null && !r.getNotes().isBlank()) {
                msg += " — " + r.getNotes();
            }

            notificationService.notifyUser(r.getUserId(), "REMINDER", msg, null);

            if (owner != null && owner.getEmail() != null) {
                emailService.sendReminderEmail(
                        owner.getEmail(),
                        owner.getName(),
                        r.getTitle(),
                        r.getNotes(),
                        nextAttempt,
                        r.getRepeatCount()
                );
            }

            r.setSentCount(nextAttempt);
            r.setLastSentAt(now);

            if (nextAttempt >= r.getRepeatCount()) {
                r.setActive(false);
            } else {
                LocalDateTime next = r.getNextTriggerAt().plusMinutes(r.getIntervalMinutes());
                while (!next.isAfter(now)) {
                    next = next.plusMinutes(r.getIntervalMinutes());
                }
                r.setNextTriggerAt(next);
            }

            reminderRepository.save(r);
        }
    }

    private Map<Long, TaggedResourceView> loadTaggedResources(List<Reminder> reminders) {
        Set<Long> ids = reminders.stream()
                .map(Reminder::getTaggedResourceIds)
                .filter(s -> s != null && !s.isBlank())
                .flatMap(s -> Arrays.stream(s.split(",")))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> {
                    try {
                        return Long.parseLong(s);
                    } catch (NumberFormatException e) {
                        return null;
                    }
                })
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        if (ids.isEmpty()) return Map.of();

        Map<Long, TaggedResourceView> map = new HashMap<>();
        for (StudyResource res : resourceRepository.findAllById(ids)) {
            map.put(res.getId(), new TaggedResourceView(res.getId(), res.getTitle(), res.getOriginalFilename()));
        }
        return map;
    }

    private ReminderView toView(Reminder r, Map<Long, TaggedResourceView> resourceMap) {
        List<TaggedResourceView> tags = new ArrayList<>();
        if (r.getTaggedResourceIds() != null && !r.getTaggedResourceIds().isBlank()) {
            for (String part : r.getTaggedResourceIds().split(",")) {
                try {
                    Long id = Long.parseLong(part.trim());
                    TaggedResourceView v = resourceMap.get(id);
                    if (v != null) tags.add(v);
                } catch (NumberFormatException ignored) {
                }
            }
        }

        return new ReminderView(
                r.getId(),
                r.getTitle(),
                r.getNotes(),
                tags,
                r.getRemindAt(),
                r.getNextTriggerAt(),
                r.getRepeatCount(),
                r.getSentCount(),
                r.getIntervalMinutes(),
                r.isActive(),
                r.getLastSentAt(),
                r.getCreatedAt()
        );
    }
}
