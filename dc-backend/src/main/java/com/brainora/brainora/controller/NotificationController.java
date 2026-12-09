package com.brainora.brainora.controller;

import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.entity.User;
import com.brainora.brainora.repository.UserRepository;
import com.brainora.brainora.service.EmailService;
import com.brainora.brainora.service.NotificationService;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;
    private final EmailService emailService;
    private final UserRepository userRepository;

    @Value("${app.mail.test-enabled:true}")
    private boolean mailTestEnabled;

    public NotificationController(
            NotificationService notificationService,
            EmailService emailService,
            UserRepository userRepository
    ) {
        this.notificationService = notificationService;
        this.emailService = emailService;
        this.userRepository = userRepository;
    }

    @GetMapping
    public Map<String, Object> list(Authentication authentication) {
        String email = authentication.getName();
        return Map.of(
                "unreadCount", notificationService.unreadCount(email),
                "items", notificationService.list(email)
        );
    }

    @GetMapping("/count")
    public Map<String, Object> count(Authentication authentication) {
        return Map.of("unreadCount", notificationService.unreadCount(authentication.getName()));
    }

    @PostMapping("/{id}/read")
    public ResponseEntity<Void> markRead(
            @PathVariable Long id,
            Authentication authentication
    ) {
        notificationService.markRead(authentication.getName(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/read-all")
    public ResponseEntity<Void> markAllRead(Authentication authentication) {
        notificationService.markAllRead(authentication.getName());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/test-email")
    public ResponseEntity<EmailService.MailResult> sendTestEmail(Authentication authentication) {
        if (!mailTestEnabled) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Test email endpoint is disabled.");
        }
        User user = userRepository.findByEmail(authentication.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        EmailService.MailResult result = emailService.sendTestEmail(user.getEmail(), user.getName());
        return ResponseEntity.ok(result);
    }
}
