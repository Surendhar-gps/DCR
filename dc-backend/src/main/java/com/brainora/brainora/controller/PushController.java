package com.brainora.brainora.controller;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.brainora.brainora.entity.User;
import com.brainora.brainora.repository.UserRepository;
import com.brainora.brainora.service.WebPushService;

@RestController
@RequestMapping("/api/push")
public class PushController {

    public record SubscribeRequest(String endpoint, Map<String, String> keys) {
    }

    public record UnsubscribeRequest(String endpoint) {
    }

    private final WebPushService webPushService;
    private final UserRepository userRepository;

    public PushController(WebPushService webPushService, UserRepository userRepository) {
        this.webPushService = webPushService;
        this.userRepository = userRepository;
    }

    @GetMapping("/vapid-key")
    public ResponseEntity<Map<String, Object>> vapidKey() {
        return ResponseEntity.ok(Map.of(
                "configured", webPushService.isConfigured(),
                "publicKey", webPushService.getPublicKey()
        ));
    }

    @PostMapping("/subscribe")
    public ResponseEntity<Map<String, Object>> subscribe(
            @RequestBody SubscribeRequest request,
            @RequestHeader(value = "User-Agent", required = false) String userAgent,
            Authentication authentication
    ) {
        Map<String, String> keys = request.keys() == null ? Map.of() : request.keys();
        webPushService.subscribe(
                authentication.getName(),
                request.endpoint(),
                keys.get("p256dh"),
                keys.get("auth"),
                userAgent
        );
        return ResponseEntity.ok(Map.of("subscribed", true));
    }

    @PostMapping("/unsubscribe")
    public ResponseEntity<Map<String, Object>> unsubscribe(
            @RequestBody UnsubscribeRequest request,
            Authentication authentication
    ) {
        webPushService.unsubscribe(authentication.getName(), request.endpoint());
        return ResponseEntity.ok(Map.of("unsubscribed", true));
    }

    @PostMapping("/test")
    public ResponseEntity<Map<String, Object>> sendTestPush(Authentication authentication) {
        User user = userRepository.findByEmail(authentication.getName()).orElseThrow();
        int sent = webPushService.sendToUserSync(
                user.getId(),
                "D-Office Push Test",
                "Phone & desktop notifications are active!",
                "/notifications"
        );
        return ResponseEntity.ok(Map.of("sentCount", sent));
    }
}
