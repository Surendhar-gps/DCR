package com.brainora.brainora.service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.entity.Reminder;
import com.brainora.brainora.entity.ReminderDelivery;
import com.brainora.brainora.entity.StudyResource;
import com.brainora.brainora.entity.User;
import com.brainora.brainora.repository.ReminderDeliveryRepository;
import com.brainora.brainora.repository.ReminderRepository;
import com.brainora.brainora.repository.StudyResourceRepository;
import com.brainora.brainora.repository.UserRepository;
import com.brainora.brainora.security.JwtUtil;

import io.jsonwebtoken.Claims;

@Service
public class ReminderService {

    private static final Logger log = LoggerFactory.getLogger(ReminderService.class);
    private static final DateTimeFormatter LOCAL_DISPLAY_FMT =
            DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a");
    private static final long ACTION_TOKEN_TTL_MS = 30L * 24 * 3600 * 1000;
    private static final int MAX_EMAIL_RETRIES = 3;
    private static final long[] RETRY_BACKOFF_MS = {0L, 1000L, 3000L};

    public record TaggedResourceView(Long id, String title, String originalFilename) {
    }

    public record DeliveryView(
            Long id,
            int occurrenceNumber,
            String channel,
            String status,
            int attempts,
            String provider,
            String lastError,
            Instant attemptedAt,
            Instant updatedAt
    ) {
    }

    public record ReminderView(
            Long id,
            String title,
            String notes,
            List<TaggedResourceView> taggedResources,
            Instant remindAt,
            Instant nextTriggerAt,
            int repeatCount,
            int sentCount,
            int intervalMinutes,
            boolean active,
            Instant lastSentAt,
            Instant createdAt,
            String timezone,
            String status,
            Instant completedAt,
            List<DeliveryView> deliveries
    ) {
    }

    public record EmailActionResult(
            Long reminderId,
            String title,
            String status,
            String frontendUrl,
            String message
    ) {
    }

    private final ReminderRepository reminderRepository;
    private final ReminderDeliveryRepository deliveryRepository;
    private final UserRepository userRepository;
    private final StudyResourceRepository resourceRepository;
    private final NotificationService notificationService;
    private final EmailService emailService;
    private final WebPushService webPushService;
    private final JwtUtil jwtUtil;
    private final Executor notificationExecutor;
    private final TransactionTemplate txTemplate;

    public ReminderService(
            ReminderRepository reminderRepository,
            ReminderDeliveryRepository deliveryRepository,
            UserRepository userRepository,
            StudyResourceRepository resourceRepository,
            NotificationService notificationService,
            EmailService emailService,
            WebPushService webPushService,
            JwtUtil jwtUtil,
            @Qualifier("notificationTaskExecutor") Executor notificationExecutor,
            PlatformTransactionManager transactionManager
    ) {
        this.reminderRepository = reminderRepository;
        this.deliveryRepository = deliveryRepository;
        this.userRepository = userRepository;
        this.resourceRepository = resourceRepository;
        this.notificationService = notificationService;
        this.emailService = emailService;
        this.webPushService = webPushService;
        this.jwtUtil = jwtUtil;
        this.notificationExecutor = notificationExecutor;
        this.txTemplate = new TransactionTemplate(transactionManager);
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    @Transactional(readOnly = true)
    public List<ReminderView> list(String email) {
        User me = findUser(email);
        List<Reminder> items = reminderRepository.findByUserIdOrderByActiveDescNextTriggerAtAscCreatedAtDesc(me.getId());
        Map<Long, TaggedResourceView> resourceMap = loadTaggedResources(items);
        Map<Long, List<DeliveryView>> deliveryMap = loadDeliveries(items);
        return items.stream()
                .map(r -> toView(r, resourceMap, deliveryMap.getOrDefault(r.getId(), List.of())))
                .toList();
    }

    @Transactional
    public ReminderView create(
            String email,
            String title,
            String notes,
            LocalDateTime remindAtUtc,
            Integer repeatCount,
            Integer intervalMinutes,
            List<Long> taggedResourceIds
    ) {
        return create(email, title, notes, remindAtUtc, repeatCount, intervalMinutes, taggedResourceIds, "Asia/Kolkata", null);
    }

    @Transactional
    public ReminderView create(
            String email,
            String title,
            String notes,
            LocalDateTime remindAtUtc,
            Integer repeatCount,
            Integer intervalMinutes,
            List<Long> taggedResourceIds,
            String timezone
    ) {
        return create(email, title, notes, remindAtUtc, repeatCount, intervalMinutes, taggedResourceIds, timezone, null);
    }

    @Transactional
    public ReminderView create(
            String email,
            String title,
            String notes,
            LocalDateTime remindAtUtc,
            Integer repeatCount,
            Integer intervalMinutes,
            List<Long> taggedResourceIds,
            String timezone,
            String frontendUrl
    ) {
        User me = findUser(email);

        String cleanTitle = title == null ? "" : title.trim();
        if (cleanTitle.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reminder title is required");
        }
        if (remindAtUtc == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reminder date and time is required");
        }

        int repeats = repeatCount == null ? 1 : Math.max(1, Math.min(repeatCount, 50));
        int interval = intervalMinutes == null ? 15 : Math.max(1, Math.min(intervalMinutes, 10080));
        String resolvedZone = AiDateTimeParser.resolveZone(timezone).getId();

        Reminder r = new Reminder();
        r.setUserId(me.getId());
        r.setTitle(cleanTitle);
        r.setNotes(notes == null || notes.isBlank() ? null : notes.trim());
        r.setRemindAt(remindAtUtc);
        r.setNextTriggerAt(remindAtUtc);
        r.setRepeatCount(repeats);
        r.setSentCount(0);
        r.setIntervalMinutes(interval);
        r.setActive(true);
        r.setStatus("ACTIVE");
        r.setCompletedAt(null);
        r.setTimezone(resolvedZone);
        if (frontendUrl != null && !frontendUrl.isBlank()) {
            r.setFrontendUrl(emailService.resolveFrontendBaseUrl(frontendUrl));
        }

        if (taggedResourceIds != null && !taggedResourceIds.isEmpty()) {
            r.setTaggedResourceIds(taggedResourceIds.stream().filter(Objects::nonNull).distinct()
                    .map(String::valueOf).collect(Collectors.joining(",")));
        }

        Reminder saved = reminderRepository.save(r);
        return toView(saved, loadTaggedResources(List.of(saved)), List.of());
    }

    @Transactional
    public ReminderView update(
            String email,
            Long id,
            String title,
            String notes,
            LocalDateTime remindAtUtc,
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
        if (remindAtUtc != null) {
            reminder.setRemindAt(remindAtUtc);
            reminder.setNextTriggerAt(remindAtUtc);
            reminder.setSentCount(0);
            reminder.setActive(true);
            reminder.setStatus("ACTIVE");
            reminder.setCompletedAt(null);
        }
        if (repeatCount != null) {
            reminder.setRepeatCount(Math.max(1, Math.min(repeatCount, 50)));
            if (reminder.getSentCount() < reminder.getRepeatCount() && !"DONE".equalsIgnoreCase(reminder.getStatus())) {
                reminder.setActive(true);
                reminder.setStatus("ACTIVE");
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
        List<DeliveryView> deliveries = deliveryRepository.findByReminderIdOrderByOccurrenceNumberAscIdAsc(saved.getId())
                .stream().map(this::toDeliveryView).toList();
        return toView(saved, loadTaggedResources(List.of(saved)), deliveries);
    }

    @Transactional
    public ReminderView markDone(String email, Long id) {
        User me = findUser(email);
        Reminder reminder = reminderRepository.findByIdAndUserId(id, me.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Reminder not found"));
        applyDoneState(reminder);
        Reminder saved = reminderRepository.save(reminder);
        List<DeliveryView> deliveries = deliveryRepository.findByReminderIdOrderByOccurrenceNumberAscIdAsc(saved.getId())
                .stream().map(this::toDeliveryView).toList();
        return toView(saved, loadTaggedResources(List.of(saved)), deliveries);
    }

    @Transactional
    public ReminderView undoDone(String email, Long id) {
        User me = findUser(email);
        Reminder reminder = reminderRepository.findByIdAndUserId(id, me.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Reminder not found"));

        LocalDateTime nowUtc = LocalDateTime.now(ZoneOffset.UTC);
        reminder.setCompletedAt(null);
        if (reminder.getSentCount() < reminder.getRepeatCount()) {
            LocalDateTime nextAt = reminder.getNextTriggerAt();
            if (nextAt == null || !nextAt.isAfter(nowUtc)) {
                nextAt = nowUtc.plusMinutes(Math.max(1, reminder.getIntervalMinutes()));
            }
            reminder.setNextTriggerAt(nextAt);
            reminder.setActive(true);
            reminder.setStatus("ACTIVE");
        } else {
            reminder.setActive(false);
            reminder.setStatus("EXPIRED");
        }

        Reminder saved = reminderRepository.save(reminder);
        List<DeliveryView> deliveries = deliveryRepository.findByReminderIdOrderByOccurrenceNumberAscIdAsc(saved.getId())
                .stream().map(this::toDeliveryView).toList();
        return toView(saved, loadTaggedResources(List.of(saved)), deliveries);
    }

    @Transactional
    public ReminderView cancel(String email, Long id) {
        User me = findUser(email);
        Reminder reminder = reminderRepository.findByIdAndUserId(id, me.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Reminder not found"));

        reminder.setActive(false);
        reminder.setStatus("CANCELLED");
        skipPendingDeliveries(reminder.getId(), "Reminder cancelled");
        notificationService.markReminderNotificationsRead(me.getId(), reminder.getId());

        Reminder saved = reminderRepository.save(reminder);
        List<DeliveryView> deliveries = deliveryRepository.findByReminderIdOrderByOccurrenceNumberAscIdAsc(saved.getId())
                .stream().map(this::toDeliveryView).toList();
        return toView(saved, loadTaggedResources(List.of(saved)), deliveries);
    }

    @Transactional
    public ReminderView snooze(String email, Long id, Integer minutes, String preset) {
        User me = findUser(email);
        Reminder reminder = reminderRepository.findByIdAndUserId(id, me.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Reminder not found"));
        applySnoozeState(reminder, minutes, preset);
        Reminder saved = reminderRepository.save(reminder);
        List<DeliveryView> deliveries = deliveryRepository.findByReminderIdOrderByOccurrenceNumberAscIdAsc(saved.getId())
                .stream().map(this::toDeliveryView).toList();
        return toView(saved, loadTaggedResources(List.of(saved)), deliveries);
    }

    @Transactional
    public ReminderView resendDelivery(String email, Long reminderId, Long deliveryId) {
        User me = findUser(email);
        Reminder reminder = reminderRepository.findByIdAndUserId(reminderId, me.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Reminder not found"));
        ReminderDelivery delivery = deliveryRepository.findByIdAndUserId(deliveryId, me.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Delivery record not found"));

        if (!Objects.equals(delivery.getReminderId(), reminder.getId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Delivery record does not belong to reminder");
        }
        if ("DONE".equalsIgnoreCase(reminder.getStatus()) || "CANCELLED".equalsIgnoreCase(reminder.getStatus())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cannot resend a completed or cancelled reminder");
        }

        delivery.setStatus("PENDING");
        delivery.setLastError(null);
        delivery.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));
        deliveryRepository.save(delivery);

        LocalDateTime nowUtc = LocalDateTime.now(ZoneOffset.UTC);
        String formattedLocal = AiDateTimeParser.formatUtc(nowUtc, reminder.getTimezone(), LOCAL_DISPLAY_FMT);
        String msg = buildNotificationMessage(reminder, delivery.getOccurrenceNumber(), formattedLocal);

        if ("EMAIL".equalsIgnoreCase(delivery.getChannel())) {
            dispatchEmailDeliveryAsync(
                    reminder.getId(),
                    reminder.getUserId(),
                    me.getEmail(),
                    me.getName(),
                    reminder.getTitle(),
                    reminder.getNotes(),
                    delivery.getOccurrenceNumber(),
                    reminder.getRepeatCount(),
                    formattedLocal,
                    reminder.getFrontendUrl(),
                    delivery.getId()
            );
        } else if ("PUSH".equalsIgnoreCase(delivery.getChannel())) {
            dispatchPushDeliveryAsync(
                    reminder.getId(),
                    reminder.getUserId(),
                    reminder.getTitle(),
                    msg,
                    delivery.getOccurrenceNumber(),
                    reminder.getRepeatCount(),
                    delivery.getId()
            );
        } else {
            notificationService.notifyReminderUser(me.getId(), reminder.getId(), msg);
            delivery.setStatus("SENT");
            delivery.setAttempts(delivery.getAttempts() + 1);
            delivery.setProvider("in_app");
            delivery.setAttemptedAt(nowUtc);
            delivery.setUpdatedAt(nowUtc);
            deliveryRepository.save(delivery);
        }

        List<DeliveryView> deliveries = deliveryRepository.findByReminderIdOrderByOccurrenceNumberAscIdAsc(reminder.getId())
                .stream().map(this::toDeliveryView).toList();
        return toView(reminder, loadTaggedResources(List.of(reminder)), deliveries);
    }

    @Transactional
    public EmailActionResult markDoneByEmailToken(String token) {
        Claims claims = parseReminderActionClaims(token, "DONE");
        Long reminderId = claims.get("reminderId", Number.class).longValue();
        Long userId = claims.get("userId", Number.class).longValue();

        Reminder reminder = reminderRepository.findByIdAndUserId(reminderId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Reminder not found"));

        boolean alreadyDone = "DONE".equalsIgnoreCase(reminder.getStatus());
        if (!alreadyDone) {
            applyDoneState(reminder);
            reminderRepository.save(reminder);
        }

        String appUrl = emailService.resolveFrontendBaseUrl(reminder.getFrontendUrl());
        return new EmailActionResult(
                reminder.getId(),
                reminder.getTitle(),
                "DONE",
                appUrl,
                alreadyDone
                        ? "This reminder was already marked as done."
                        : "Reminder marked as done. Any remaining scheduled repeats have been cancelled."
        );
    }

    @Transactional
    public EmailActionResult snoozeByEmailToken(String token, Integer minutes, String preset) {
        Claims claims = parseReminderActionClaims(token, "SNOOZE");
        Long reminderId = claims.get("reminderId", Number.class).longValue();
        Long userId = claims.get("userId", Number.class).longValue();

        Reminder reminder = reminderRepository.findByIdAndUserId(reminderId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Reminder not found"));

        applySnoozeState(reminder, minutes, preset);
        reminderRepository.save(reminder);

        String appUrl = emailService.resolveFrontendBaseUrl(reminder.getFrontendUrl());
        return new EmailActionResult(
                reminder.getId(),
                reminder.getTitle(),
                reminder.getStatus(),
                appUrl,
                "Reminder snoozed."
        );
    }

    @Transactional
    public void delete(String email, Long id) {
        User me = findUser(email);
        Reminder reminder = reminderRepository.findByIdAndUserId(id, me.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Reminder not found"));
        deliveryRepository.deleteByReminderId(reminder.getId());
        reminderRepository.delete(reminder);
    }

    @Scheduled(fixedDelay = 10000)
    public void processDueReminders() {
        LocalDateTime nowUtc = LocalDateTime.now(ZoneOffset.UTC);
        List<Reminder> due = reminderRepository.findByActiveTrueAndNextTriggerAtLessThanEqual(nowUtc);
        if (due.isEmpty()) return;

        Map<Long, User> users = userRepository.findAllById(
                        due.stream().map(Reminder::getUserId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(User::getId, u -> u));

        for (Reminder r : due) {
            ClaimedOccurrence claimed = txTemplate.execute(status -> {
                if (!"ACTIVE".equalsIgnoreCase(r.getStatus())) {
                    return null;
                }
                if (r.getSentCount() >= r.getRepeatCount()) {
                    reminderRepository.claimOccurrence(
                            r.getId(), r.getSentCount(), r.getSentCount(), nowUtc, false, "EXPIRED", r.getNextTriggerAt());
                    return null;
                }
                int nextAttempt = r.getSentCount() + 1;
                boolean nextActive = nextAttempt < r.getRepeatCount();
                String nextStatus = nextActive ? "ACTIVE" : "EXPIRED";
                LocalDateTime nextAt = r.getNextTriggerAt();
                if (nextActive) {
                    nextAt = r.getNextTriggerAt().plusMinutes(r.getIntervalMinutes());
                    while (!nextAt.isAfter(nowUtc)) {
                        nextAt = nextAt.plusMinutes(r.getIntervalMinutes());
                    }
                }
                int rows = reminderRepository.claimOccurrence(
                        r.getId(), r.getSentCount(), nextAttempt, nowUtc, nextActive, nextStatus, nextAt);
                if (rows != 1) {
                    return null;
                }
                Long inAppId = ensureDeliveryRow(r.getId(), r.getUserId(), nextAttempt, "IN_APP", "PENDING");
                Long emailId = ensureDeliveryRow(r.getId(), r.getUserId(), nextAttempt, "EMAIL", "PENDING");
                Long pushId = ensureDeliveryRow(r.getId(), r.getUserId(), nextAttempt, "PUSH", "PENDING");
                return new ClaimedOccurrence(nextAttempt, inAppId, emailId, pushId);
            });

            if (claimed == null) {
                continue;
            }

            User owner = users.get(r.getUserId());
            String formattedLocal = AiDateTimeParser.formatUtc(nowUtc, r.getTimezone(), LOCAL_DISPLAY_FMT);
            String msg = buildNotificationMessage(r, claimed.occurrenceNumber(), formattedLocal);

            log.info("Dispatching reminder id={} occurrence={}/{} userId={}",
                    r.getId(), claimed.occurrenceNumber(), r.getRepeatCount(), r.getUserId());

            if (isDeliverable(r.getId())) {
                try {
                    notificationService.notifyReminderUser(r.getUserId(), r.getId(), msg);
                    updateDeliveryRow(claimed.inAppDeliveryId(), "SENT", 1, "in_app", null, nowUtc);
                } catch (Exception ex) {
                    updateDeliveryRow(claimed.inAppDeliveryId(), "FAILED", 1, "in_app", ex.getMessage(), nowUtc);
                }
            } else {
                updateDeliveryRow(claimed.inAppDeliveryId(), "SKIPPED", 0, "in_app", "Stopped before dispatch", nowUtc);
            }

            dispatchEmailDeliveryAsync(
                    r.getId(),
                    r.getUserId(),
                    owner != null ? owner.getEmail() : null,
                    owner != null ? owner.getName() : null,
                    r.getTitle(),
                    r.getNotes(),
                    claimed.occurrenceNumber(),
                    r.getRepeatCount(),
                    formattedLocal,
                    r.getFrontendUrl(),
                    claimed.emailDeliveryId()
            );

            dispatchPushDeliveryAsync(
                    r.getId(),
                    r.getUserId(),
                    r.getTitle(),
                    msg,
                    claimed.occurrenceNumber(),
                    r.getRepeatCount(),
                    claimed.pushDeliveryId()
            );
        }
    }

    private void dispatchEmailDeliveryAsync(
            Long reminderId,
            Long userId,
            String toEmail,
            String userName,
            String title,
            String notes,
            int occurrenceNumber,
            int totalRepeats,
            String formattedLocal,
            String frontendUrl,
            Long deliveryId
    ) {
        notificationExecutor.execute(() -> {
            if (toEmail == null || toEmail.isBlank()) {
                updateDeliveryRow(deliveryId, "FAILED", 1, "none", "Owner email missing", LocalDateTime.now(ZoneOffset.UTC));
                return;
            }

            String doneToken = jwtUtil.generateReminderActionToken(reminderId, userId, "DONE", ACTION_TOKEN_TTL_MS);

            for (int attempt = 1; attempt <= MAX_EMAIL_RETRIES; attempt++) {
                if (attempt > 1) {
                    try {
                        Thread.sleep(RETRY_BACKOFF_MS[attempt - 1]);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }

                if (!isDeliverable(reminderId)) {
                    log.info("Skipping reminder email id={} occurrence={}/{} because series was marked done/cancelled",
                            reminderId, occurrenceNumber, totalRepeats);
                    updateDeliveryRow(
                            deliveryId,
                            "SKIPPED",
                            attempt - 1,
                            "none",
                            "Skipped because reminder was marked done or cancelled",
                            LocalDateTime.now(ZoneOffset.UTC)
                    );
                    return;
                }

                LocalDateTime attemptUtc = LocalDateTime.now(ZoneOffset.UTC);
                EmailService.MailResult result = emailService.sendReminderEmailSync(
                        toEmail,
                        userName,
                        title,
                        notes,
                        occurrenceNumber,
                        totalRepeats,
                        formattedLocal,
                        frontendUrl,
                        doneToken
                );

                if (result.sent()) {
                    updateDeliveryRow(deliveryId, "SENT", attempt, result.provider(), null, attemptUtc);
                    return;
                }

                updateDeliveryRow(deliveryId, "FAILED", attempt, result.provider(), result.message(), attemptUtc);
                log.warn("Reminder email failed id={} occurrence={}/{} attempt={}/{} provider={} error={}",
                        reminderId, occurrenceNumber, totalRepeats, attempt, MAX_EMAIL_RETRIES,
                        result.provider(), result.message());
            }
        });
    }

    private void dispatchPushDeliveryAsync(
            Long reminderId,
            Long userId,
            String title,
            String msg,
            int occurrenceNumber,
            int totalRepeats,
            Long deliveryId
    ) {
        notificationExecutor.execute(() -> {
            if (!isDeliverable(reminderId)) {
                updateDeliveryRow(
                        deliveryId,
                        "SKIPPED",
                        0,
                        "web_push",
                        "Skipped because reminder was marked done or cancelled",
                        LocalDateTime.now(ZoneOffset.UTC)
                );
                return;
            }

            String doneToken = jwtUtil.generateReminderActionToken(reminderId, userId, "DONE", ACTION_TOKEN_TTL_MS);
            String snoozeToken = jwtUtil.generateReminderActionToken(reminderId, userId, "SNOOZE", ACTION_TOKEN_TTL_MS);
            LocalDateTime attemptUtc = LocalDateTime.now(ZoneOffset.UTC);

            WebPushService.PushResult pushResult = webPushService.sendReminderPushSync(
                    userId,
                    "Reminder (" + occurrenceNumber + "/" + totalRepeats + "): " + title,
                    msg,
                    "/reminders",
                    doneToken,
                    snoozeToken
            );

            if (pushResult.sent() && pushResult.deliveredCount() > 0) {
                updateDeliveryRow(deliveryId, "SENT", 1, "web_push", null, attemptUtc);
            } else if ("No subscriptions".equalsIgnoreCase(pushResult.detail())
                    || "VAPID disabled".equalsIgnoreCase(pushResult.detail())) {
                updateDeliveryRow(deliveryId, "SKIPPED", 0, "web_push", pushResult.detail(), attemptUtc);
            } else {
                updateDeliveryRow(deliveryId, "FAILED", 1, "web_push", pushResult.detail(), attemptUtc);
            }
        });
    }

    private boolean isDeliverable(Long reminderId) {
        return Boolean.TRUE.equals(txTemplate.execute(status -> {
            Optional<Reminder> opt = reminderRepository.findById(reminderId);
            if (opt.isEmpty()) return false;
            String st = opt.get().getStatus();
            return !"DONE".equalsIgnoreCase(st) && !"CANCELLED".equalsIgnoreCase(st);
        }));
    }

    private Long ensureDeliveryRow(Long reminderId, Long userId, int occurrenceNumber, String channel, String initialStatus) {
        ReminderDelivery row = deliveryRepository
                .findByReminderIdAndOccurrenceNumberAndChannel(reminderId, occurrenceNumber, channel)
                .orElseGet(() -> {
                    ReminderDelivery d = new ReminderDelivery();
                    d.setReminderId(reminderId);
                    d.setUserId(userId);
                    d.setOccurrenceNumber(occurrenceNumber);
                    d.setChannel(channel);
                    d.setStatus(initialStatus);
                    d.setAttempts(0);
                    return d;
                });
        row.setStatus(initialStatus);
        row.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));
        return deliveryRepository.save(row).getId();
    }

    private void updateDeliveryRow(
            Long deliveryId,
            String status,
            int attempts,
            String provider,
            String lastError,
            LocalDateTime attemptedAt
    ) {
        if (deliveryId == null) return;
        txTemplate.executeWithoutResult(tx -> deliveryRepository.findById(deliveryId).ifPresent(d -> {
            d.setStatus(status);
            d.setAttempts(attempts);
            d.setProvider(provider);
            d.setLastError(truncate(lastError, 950));
            d.setAttemptedAt(attemptedAt);
            d.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));
            deliveryRepository.save(d);
        }));
    }

    private void applyDoneState(Reminder reminder) {
        reminder.setActive(false);
        reminder.setStatus("DONE");
        reminder.setCompletedAt(LocalDateTime.now(ZoneOffset.UTC));
        skipPendingDeliveries(reminder.getId(), "Reminder marked done");
        notificationService.markReminderNotificationsRead(reminder.getUserId(), reminder.getId());
    }

    private void applySnoozeState(Reminder reminder, Integer minutes, String preset) {
        LocalDateTime nowUtc = LocalDateTime.now(ZoneOffset.UTC);
        LocalDateTime targetUtc;

        if ("tomorrow".equalsIgnoreCase(preset)) {
            ZoneId zone = AiDateTimeParser.resolveZone(reminder.getTimezone());
            ZonedDateTime tomorrowMorning = ZonedDateTime.now(zone)
                    .plusDays(1)
                    .withHour(9)
                    .withMinute(0)
                    .withSecond(0)
                    .withNano(0);
            targetUtc = tomorrowMorning.withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
        } else {
            int mins;
            if ("10m".equalsIgnoreCase(preset)) {
                mins = 10;
            } else if ("1h".equalsIgnoreCase(preset)) {
                mins = 60;
            } else if (minutes != null && minutes > 0) {
                mins = Math.min(minutes, 10080);
            } else {
                mins = 10;
            }
            targetUtc = nowUtc.plusMinutes(mins);
        }

        if (reminder.getSentCount() >= reminder.getRepeatCount()) {
            reminder.setRepeatCount(reminder.getSentCount() + 1);
        }
        reminder.setNextTriggerAt(targetUtc);
        reminder.setActive(true);
        reminder.setStatus("ACTIVE");
        reminder.setCompletedAt(null);
        notificationService.markReminderNotificationsRead(reminder.getUserId(), reminder.getId());
    }

    private void skipPendingDeliveries(Long reminderId, String reason) {
        List<ReminderDelivery> existing = deliveryRepository.findByReminderIdOrderByOccurrenceNumberAscIdAsc(reminderId);
        LocalDateTime nowUtc = LocalDateTime.now(ZoneOffset.UTC);
        for (ReminderDelivery d : existing) {
            if ("PENDING".equalsIgnoreCase(d.getStatus())) {
                d.setStatus("SKIPPED");
                d.setLastError(reason);
                d.setUpdatedAt(nowUtc);
                deliveryRepository.save(d);
            }
        }
    }

    private Claims parseReminderActionClaims(String token, String expectedAction) {
        if (token == null || token.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Action token is required");
        }
        try {
            Claims claims = jwtUtil.parseToken(token.trim());
            String purpose = claims.get("purpose", String.class);
            String action = claims.get("action", String.class);
            if (!"REMINDER_ACTION".equals(purpose) || !expectedAction.equalsIgnoreCase(action)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Invalid reminder action token");
            }
            return claims;
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This reminder link is invalid or has expired");
        }
    }

    private String buildNotificationMessage(Reminder r, int occurrence, String formattedLocal) {
        String msg = "Reminder (" + occurrence + "/" + r.getRepeatCount() + ") · "
                + formattedLocal + " — " + r.getTitle();
        if (r.getNotes() != null && !r.getNotes().isBlank()) {
            msg += " — " + r.getNotes();
        }
        return msg;
    }

    private static String truncate(String value, int maxLen) {
        if (value == null) return null;
        return value.length() <= maxLen ? value : value.substring(0, maxLen) + "...";
    }

    private Map<Long, List<DeliveryView>> loadDeliveries(List<Reminder> reminders) {
        List<Long> ids = reminders.stream().map(Reminder::getId).filter(Objects::nonNull).toList();
        if (ids.isEmpty()) return Map.of();
        Map<Long, List<DeliveryView>> map = new HashMap<>();
        for (ReminderDelivery d : deliveryRepository.findByReminderIdInOrderByOccurrenceNumberAscIdAsc(ids)) {
            map.computeIfAbsent(d.getReminderId(), ignored -> new ArrayList<>()).add(toDeliveryView(d));
        }
        return map;
    }

    private DeliveryView toDeliveryView(ReminderDelivery d) {
        return new DeliveryView(
                d.getId(),
                d.getOccurrenceNumber(),
                d.getChannel(),
                d.getStatus(),
                d.getAttempts(),
                d.getProvider(),
                d.getLastError(),
                AiDateTimeParser.toUtcInstant(d.getAttemptedAt()),
                AiDateTimeParser.toUtcInstant(d.getUpdatedAt())
        );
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

    private ReminderView toView(
            Reminder r,
            Map<Long, TaggedResourceView> resourceMap,
            List<DeliveryView> deliveries
    ) {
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
                AiDateTimeParser.toUtcInstant(r.getRemindAt()),
                AiDateTimeParser.toUtcInstant(r.getNextTriggerAt()),
                r.getRepeatCount(),
                r.getSentCount(),
                r.getIntervalMinutes(),
                r.isActive(),
                AiDateTimeParser.toUtcInstant(r.getLastSentAt()),
                AiDateTimeParser.toUtcInstant(r.getCreatedAt()),
                r.getTimezone() == null ? "Asia/Kolkata" : r.getTimezone(),
                r.getStatus(),
                AiDateTimeParser.toUtcInstant(r.getCompletedAt()),
                deliveries
        );
    }

    private record ClaimedOccurrence(
            int occurrenceNumber,
            Long inAppDeliveryId,
            Long emailDeliveryId,
            Long pushDeliveryId
    ) {
    }
}
