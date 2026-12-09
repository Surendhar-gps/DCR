package com.brainora.brainora.service;

import java.nio.charset.StandardCharsets;
import java.security.Security;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.http.HttpResponse;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.entity.PushSubscription;
import com.brainora.brainora.entity.User;
import com.brainora.brainora.repository.PushSubscriptionRepository;
import com.brainora.brainora.repository.UserRepository;

import jakarta.annotation.PostConstruct;
import nl.martijndwars.webpush.Notification;
import nl.martijndwars.webpush.PushService;

@Service
public class WebPushService {

    public record PushResult(boolean sent, int deliveredCount, String detail) {
    }

    private static final Logger log = LoggerFactory.getLogger(WebPushService.class);

    private final PushSubscriptionRepository subscriptionRepository;
    private final UserRepository userRepository;

    @Value("${app.push.vapid-public-key:}")
    private String vapidPublicKey;

    @Value("${app.push.vapid-private-key:}")
    private String vapidPrivateKey;

    @Value("${app.push.subject:mailto:workspace.dcr@gmail.com}")
    private String vapidSubject;

    private PushService pushService;

    public WebPushService(
            PushSubscriptionRepository subscriptionRepository,
            UserRepository userRepository
    ) {
        this.subscriptionRepository = subscriptionRepository;
        this.userRepository = userRepository;
    }

    @PostConstruct
    void init() {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
        if (vapidPublicKey != null && !vapidPublicKey.isBlank()
                && vapidPrivateKey != null && !vapidPrivateKey.isBlank()) {
            try {
                this.pushService = new PushService(vapidPublicKey.trim(), vapidPrivateKey.trim(), vapidSubject);
                log.info("Web Push initialized cleanly with configured VAPID keys.");
            } catch (Exception ex) {
                log.warn("Invalid VAPID keys configured; Web Push disabled ({})", ex.getMessage());
            }
        } else {
            log.info("VAPID keys not set; Web Push notifications are disabled.");
        }
    }

    public boolean isConfigured() {
        return pushService != null && vapidPublicKey != null && !vapidPublicKey.isBlank();
    }

    public String getPublicKey() {
        return vapidPublicKey == null ? "" : vapidPublicKey.trim();
    }

    @Transactional
    public void subscribe(String userEmail, String endpoint, String p256dh, String auth, String userAgent) {
        if (endpoint == null || endpoint.isBlank() || p256dh == null || p256dh.isBlank() || auth == null || auth.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid push subscription payload.");
        }
        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));

        PushSubscription sub = subscriptionRepository.findByEndpoint(endpoint.trim())
                .orElseGet(PushSubscription::new);
        sub.setUserId(user.getId());
        sub.setEndpoint(endpoint.trim());
        sub.setP256dh(p256dh.trim());
        sub.setAuth(auth.trim());
        sub.setUserAgent(userAgent == null ? null : userAgent.substring(0, Math.min(280, userAgent.length())));
        subscriptionRepository.save(sub);
    }

    @Transactional
    public void unsubscribe(String userEmail, String endpoint) {
        if (endpoint == null || endpoint.isBlank()) return;
        userRepository.findByEmail(userEmail)
                .ifPresent(user -> subscriptionRepository.deleteByUserIdAndEndpoint(user.getId(), endpoint.trim()));
    }

    @Async("notificationTaskExecutor")
    public void sendToUser(Long userId, String title, String body, String url) {
        if (!isConfigured() || userId == null) {
            return;
        }
        sendToUserInternal(userId, title, body, url, null, null);
    }

    public int sendToUserSync(Long userId, String title, String body, String url) {
        return sendToUserInternal(userId, title, body, url, null, null).deliveredCount();
    }

    public PushResult sendReminderPushSync(
            Long userId,
            String title,
            String body,
            String url,
            String doneToken,
            String snoozeToken
    ) {
        return sendToUserInternal(userId, title, body, url, doneToken, snoozeToken);
    }

    private PushResult sendToUserInternal(
            Long userId,
            String title,
            String body,
            String url,
            String doneToken,
            String snoozeToken
    ) {
        if (!isConfigured() || userId == null) {
            return new PushResult(false, 0, "Web Push VAPID keys not configured.");
        }
        List<PushSubscription> subs = subscriptionRepository.findByUserId(userId);
        if (subs.isEmpty()) {
            return new PushResult(false, 0, "No active push subscriptions for user.");
        }

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("title", title == null ? "D-Office" : title);
        data.put("body", body == null ? "" : body);
        data.put("url", url == null || url.isBlank() ? "/" : url);
        if (doneToken != null && !doneToken.isBlank()) {
            data.put("doneToken", doneToken);
            data.put("donePath", "/reminders/done?token=" + doneToken);
        }
        if (snoozeToken != null && !snoozeToken.isBlank()) {
            data.put("snoozeToken", snoozeToken);
            data.put("snoozePath", "/reminders/done?snoozeToken=" + snoozeToken);
        }

        String payload = toJson(data);
        int delivered = 0;
        String lastErr = null;
        for (PushSubscription sub : subs) {
            try {
                Notification notification = new Notification(
                        sub.getEndpoint(),
                        sub.getP256dh(),
                        sub.getAuth(),
                        payload.getBytes(StandardCharsets.UTF_8)
                );
                HttpResponse response = pushService.send(notification);
                int status = response.getStatusLine().getStatusCode();
                if (status >= 200 && status < 300) {
                    delivered++;
                    log.info("Web Push sent (HTTP {}) to userId={}", status, userId);
                } else if (status == 404 || status == 410) {
                    subscriptionRepository.delete(sub);
                    lastErr = "Subscription expired (HTTP " + status + ")";
                    log.info("Removed expired Web Push subscription (HTTP {}) for userId={}", status, userId);
                } else {
                    lastErr = "HTTP " + status;
                    log.warn("Web Push delivery returned HTTP {} for userId={}", status, userId);
                }
            } catch (Exception ex) {
                lastErr = ex.getMessage();
                log.warn("Web Push delivery error for userId={}: {}", userId, ex.getMessage());
            }
        }
        if (delivered > 0) {
            return new PushResult(true, delivered, "Delivered to " + delivered + " subscription(s).");
        }
        return new PushResult(false, 0, lastErr == null ? "Push delivery failed." : lastErr);
    }

    private static String toJson(Map<String, Object> map) {
        StringBuilder sb = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, Object> e : map.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            sb.append('"').append(escape(e.getKey())).append("\":\"")
                    .append(escape(String.valueOf(e.getValue()))).append('"');
        }
        return sb.append('}').toString();
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "");
    }
}
