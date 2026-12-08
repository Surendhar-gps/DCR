package com.brainora.brainora.service;

import java.time.LocalDateTime;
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

    public NotificationService(
            NotificationRepository notificationRepository,
            UserRepository userRepository,
            EmailService emailService
    ) {
        this.notificationRepository = notificationRepository;
        this.userRepository = userRepository;
        this.emailService = emailService;
    }

    public record NotificationView(
            Long id,
            String type,
            String message,
            Long resourceId,
            boolean seen,
            LocalDateTime createdAt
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

    private Notification build(Long userId, String type, String message, Long resourceId) {

        Notification notification = new Notification();
        notification.setUserId(userId);
        notification.setType(type);
        notification.setMessage(
                message.length() > 500 ? message.substring(0, 497) + "..." : message
        );
        notification.setResourceId(resourceId);

        return notification;
    }

    // Sends one notification to every student except one (or to all if null)
    @Transactional
    public void notifyAllExcept(Long exceptUserId, String type, String message, Long resourceId) {

        List<Notification> batch = userRepository.findAll()
                .stream()
                .filter(user -> !user.getId().equals(exceptUserId))
                .map(user -> build(user.getId(), type, message, resourceId))
                .toList();

        notificationRepository.saveAll(batch);
    }

    @Transactional
    public void notifyUser(Long userId, String type, String message, Long resourceId) {
        notificationRepository.save(build(userId, type, message, resourceId));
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
        if (user == null || user.getId() == null) return;
        notificationRepository.save(build(user.getId(), type, message, resourceId));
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
    }

    @Transactional(readOnly = true)
    public List<NotificationView> list(String email) {

        return notificationRepository
                .findTop50ByUserIdOrderByCreatedAtDesc(userId(email))
                .stream()
                .map(n -> new NotificationView(
                        n.getId(),
                        n.getType(),
                        n.getMessage(),
                        n.getResourceId(),
                        n.isSeen(),
                        n.getCreatedAt()
                ))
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
