package com.brainora.brainora.service;

import java.time.Instant;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.entity.Notification;
import com.brainora.brainora.entity.User;
import com.brainora.brainora.repository.NotificationRepository;
import com.brainora.brainora.repository.UserRepository;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final EmailService emailService;
    private final WebPushService webPushService;

    public NotificationService(
            NotificationRepository notificationRepository,
            UserRepository userRepository,
            EmailService emailService,
            WebPushService webPushService
    ) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
        this.emailService = emailService;
        this.webPushService = webPushService;
    }

    public record NotificationView(
            Long id,
            String type,
            String message,
            Long resourceId,
            Long reminderId,
            Long groupId,
            String senderName,
            String senderAvatarUrl,
            boolean seen,
            Instant createdAt
    ) {
    }

    private Long userId(String email) {
        return userRepository.findByEmail(email)
                .map(User::getId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "User not found"
                ));
    }

    private Notification build(Long userId, String type, String message, Long resourceId, Long reminderId, Long groupId, Long senderId) {
        Notification notification = new Notification();
        notification.setUserId(userId);
        notification.setType(type);
        notification.setMessage(
                message.length() > 500 ? message.substring(0, 497) + "..." : message
        );
        notification.setResourceId(resourceId);
        notification.setReminderId(reminderId);
        notification.setGroupId(groupId);
        notification.setSenderId(senderId);
        return notification;
    }

    @Transactional
    public void notifyAllExcept(Long exceptUserId, String type, String message, Long resourceId) {
        List<Notification> batch = userRepository.findAll()
                .stream()
                .filter(user -> !user.getId().equals(exceptUserId))
                .map(user -> build(user.getId(), type, message, resourceId, null, null, exceptUserId))
                .toList();

        notificationRepository.saveAll(batch);
    }

    @Transactional
    public void notifyUser(Long userId, String type, String message, Long resourceId) {
        notificationRepository.save(build(userId, type, message, resourceId, null, null, null));
    }

    @Transactional
    public void notifyReminderUser(Long userId, Long reminderId, String message) {
        notificationRepository.save(build(userId, "REMINDER", message, null, reminderId, null, null));
    }

    @Transactional
    public void markReminderNotificationsRead(Long userId, Long reminderId) {
        if (userId == null || reminderId == null) return;
        notificationRepository.findByUserIdAndReminderIdAndSeenFalse(userId, reminderId)
                .forEach(n -> n.setSeen(true));
    }

    @Transactional
    public void notifyUserWithEmail(
            User user,
            String type,
            String message,
            Long resourceId,
            String emailSubject,
            String emailHeading,
            String ctaLabel,
            String ctaPath
    ) {
        notifyUserWithEmail(user, type, message, resourceId, emailSubject, emailHeading, ctaLabel, ctaPath, null, null);
    }

    @Transactional
    public void notifyUserWithEmail(
            User user,
            String type,
            String message,
            Long resourceId,
            String emailSubject,
            String emailHeading,
            String ctaLabel,
            String ctaPath,
            String bannerColor1,
            String bannerColor2
    ) {
        notifyGroupUserWithEmail(user, type, message, resourceId, null, emailSubject, emailHeading, ctaLabel, ctaPath, bannerColor1, bannerColor2);
    }

    @Transactional
    public void notifyGroupUserWithEmail(
            User user,
            String type,
            String message,
            Long resourceId,
            Long groupId,
            String emailSubject,
            String emailHeading,
            String ctaLabel,
            String ctaPath,
            String bannerColor1,
            String bannerColor2
    ) {
        notifyGroupUserWithEmail(user, type, message, resourceId, groupId, null, emailSubject, emailHeading, ctaLabel, ctaPath, bannerColor1, bannerColor2);
    }

    @Transactional
    public void notifyGroupUserWithEmail(
            User user,
            String type,
            String message,
            Long resourceId,
            Long groupId,
            Long senderId,
            String emailSubject,
            String emailHeading,
            String ctaLabel,
            String ctaPath,
            String bannerColor1,
            String bannerColor2
    ) {
        if (user == null || user.getId() == null) return;
        notificationRepository.save(build(user.getId(), type, message, resourceId, null, groupId, senderId));
        emailService.sendHtmlEmail(
                user.getEmail(),
                user.getName(),
                emailSubject,
                emailHeading,
                message,
                ctaLabel,
                ctaPath,
                bannerColor1,
                bannerColor2
        );
        webPushService.sendToUser(
                user.getId(),
                emailHeading == null || emailHeading.isBlank() ? "D-Office Notification" : emailHeading,
                message,
                ctaPath
        );
    }

    @Transactional(readOnly = true)
    public List<NotificationView> list(String email) {
        List<Notification> rows = notificationRepository.findTop50ByUserIdOrderByCreatedAtDesc(userId(email));
        List<Long> senderIds = rows.stream()
                .map(Notification::getSenderId)
                .filter(id -> id != null)
                .distinct()
                .toList();
        java.util.Map<Long, User> senders = senderIds.isEmpty()
                ? java.util.Map.of()
                : userRepository.findAllById(senderIds).stream()
                        .collect(java.util.stream.Collectors.toMap(User::getId, u -> u));

        return rows.stream()
                .map(n -> {
                    User sender = n.getSenderId() != null ? senders.get(n.getSenderId()) : null;
                    return new NotificationView(
                            n.getId(),
                            n.getType(),
                            n.getMessage(),
                            n.getResourceId(),
                            n.getReminderId(),
                            n.getGroupId(),
                            sender != null ? sender.getName() : null,
                            sender != null ? UserProfileService.buildAvatarUrl(sender) : null,
                            n.isSeen(),
                            AiDateTimeParser.toUtcInstant(n.getCreatedAt())
                    );
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public long unreadCount(String email) {
        return notificationRepository.countByUserIdAndSeenFalse(userId(email));
    }

    @Transactional
    public void markRead(String email, Long id) {
        notificationRepository.findByIdAndUserId(id, userId(email))
                .ifPresent(n -> n.setSeen(true));
    }

    @Transactional
    public void markAllRead(String email) {
        notificationRepository.findByUserIdAndSeenFalse(userId(email))
                .forEach(n -> n.setSeen(true));
    }
}
