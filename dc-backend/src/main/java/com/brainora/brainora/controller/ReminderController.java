package com.brainora.brainora.controller;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.service.AiDateTimeParser;
import com.brainora.brainora.service.ReminderService;

import jakarta.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/reminders")
public class ReminderController {

    public record CreateReminderRequest(
            String title,
            String notes,
            String remindAt,
            Integer repeatCount,
            Integer intervalMinutes,
            List<Long> taggedResourceIds,
            String timezone
    ) {
    }

    public record SnoozeRequest(Integer minutes, String preset) {
    }

    public record EmailActionRequest(String token, Integer minutes, String preset) {
    }

    private final ReminderService reminderService;

    public ReminderController(ReminderService reminderService) {
        this.reminderService = reminderService;
    }

    @GetMapping
    public List<ReminderService.ReminderView> list(Authentication authentication) {
        return reminderService.list(authentication.getName());
    }

    @PostMapping
    public ReminderService.ReminderView create(
            @RequestBody CreateReminderRequest request,
            Authentication authentication,
            HttpServletRequest servletRequest
    ) {
        LocalDateTime utcWhen = AiDateTimeParser.parseDateTimeUtc(request.remindAt(), request.timezone())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reminder date and time is required."));
        return reminderService.create(
                authentication.getName(),
                request.title(),
                request.notes(),
                utcWhen,
                request.repeatCount(),
                request.intervalMinutes(),
                request.taggedResourceIds(),
                request.timezone(),
                extractFrontendOrigin(servletRequest)
        );
    }

    @PatchMapping("/{id}")
    public ReminderService.ReminderView update(
            @PathVariable Long id,
            @RequestBody CreateReminderRequest request,
            Authentication authentication
    ) {
        LocalDateTime utcWhen = null;
        if (request.remindAt() != null && !request.remindAt().isBlank()) {
            utcWhen = AiDateTimeParser.parseDateTimeUtc(request.remindAt(), request.timezone())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid reminder date/time."));
        }
        return reminderService.update(
                authentication.getName(),
                id,
                request.title(),
                request.notes(),
                utcWhen,
                request.repeatCount(),
                request.intervalMinutes(),
                request.taggedResourceIds()
        );
    }

    @PostMapping("/{id}/done")
    public ReminderService.ReminderView markDone(@PathVariable Long id, Authentication authentication) {
        return reminderService.markDone(authentication.getName(), id);
    }

    @PostMapping("/{id}/undo")
    public ReminderService.ReminderView undoDone(@PathVariable Long id, Authentication authentication) {
        return reminderService.undoDone(authentication.getName(), id);
    }

    @PostMapping("/{id}/cancel")
    public ReminderService.ReminderView cancel(@PathVariable Long id, Authentication authentication) {
        return reminderService.cancel(authentication.getName(), id);
    }

    @PostMapping("/{id}/snooze")
    public ReminderService.ReminderView snooze(
            @PathVariable Long id,
            @RequestBody(required = false) SnoozeRequest request,
            Authentication authentication
    ) {
        Integer minutes = (request != null && request.minutes() != null) ? request.minutes() : Integer.valueOf(10);
        String preset = request != null ? request.preset() : null;
        return reminderService.snooze(authentication.getName(), id, minutes, preset);
    }

    @PostMapping("/{id}/deliveries/{deliveryId}/resend")
    public ReminderService.ReminderView resendDelivery(
            @PathVariable Long id,
            @PathVariable Long deliveryId,
            Authentication authentication
    ) {
        return reminderService.resendDelivery(authentication.getName(), id, deliveryId);
    }

    @PostMapping("/email-done")
    public ReminderService.EmailActionResult emailDonePost(@RequestBody EmailActionRequest request) {
        String token = request != null ? request.token() : null;
        return reminderService.markDoneByEmailToken(token);
    }

    @GetMapping(value = "/email-done", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> emailDoneHtml(@RequestParam("token") String token) {
        try {
            ReminderService.EmailActionResult result = reminderService.markDoneByEmailToken(token);
            String openUrl = escapeHtml(result.frontendUrl() + "/reminders");
            String html = """
                    <!doctype html>
                    <html lang="en">
                    <head>
                      <meta charset="utf-8" />
                      <meta name="viewport" content="width=device-width,initial-scale=1" />
                      <title>Reminder Done - D-Office</title>
                      <style>
                        body{margin:0;min-height:100vh;display:flex;align-items:center;justify-content:center;background:#f8fafc;font-family:Inter,system-ui,-apple-system,sans-serif;color:#0f172a;padding:16px;}
                        .card{max-width:440px;width:100%;background:#fff;border:1px solid #e2e8f0;border-radius:16px;padding:28px;box-shadow:0 8px 24px rgba(15,23,42,.06);}
                        .badge{display:inline-block;padding:4px 10px;border-radius:999px;background:#ecfdf5;color:#047857;font-size:12px;font-weight:700;margin-bottom:12px;}
                        h1{margin:0 0 8px;font-size:20px;}
                        p{margin:0 0 18px;color:#475569;font-size:14px;line-height:1.6;}
                        .btn{display:inline-block;background:#0f172a;color:#fff;text-decoration:none;padding:11px 18px;border-radius:10px;font-size:14px;font-weight:600;}
                      </style>
                    </head>
                    <body>
                      <div class="card">
                        <div class="badge">Done</div>
                        <h1>%s</h1>
                        <p>%s</p>
                        <a class="btn" href="%s">Open D-Office</a>
                      </div>
                    </body>
                    </html>
                    """.formatted(escapeHtml(result.title()), escapeHtml(result.message()), openUrl);
            return ResponseEntity.ok(html);
        } catch (ResponseStatusException e) {
            String html = """
                    <!doctype html>
                    <html lang="en"><body style="font-family:Inter,sans-serif;padding:32px;background:#f8fafc;color:#0f172a;">
                      <h2>Unable to update reminder</h2>
                      <p>%s</p>
                    </body></html>
                    """.formatted(escapeHtml(e.getReason() != null ? e.getReason() : "Invalid or expired link."));
            return ResponseEntity.status(e.getStatusCode()).body(html);
        }
    }

    @PostMapping("/email-snooze")
    public ReminderService.EmailActionResult emailSnoozePost(@RequestBody EmailActionRequest request) {
        if (request == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Token is required");
        }
        return reminderService.snoozeByEmailToken(request.token(), request.minutes(), request.preset());
    }

    @DeleteMapping("/{id}")
    public void delete(
            @PathVariable Long id,
            Authentication authentication
    ) {
        reminderService.delete(authentication.getName(), id);
    }

    private static String extractFrontendOrigin(HttpServletRequest request) {
        if (request == null) return null;
        String origin = request.getHeader("Origin");
        if (origin != null && !origin.isBlank()) {
            return origin.trim();
        }
        String referer = request.getHeader("Referer");
        if (referer != null && !referer.isBlank()) {
            try {
                URI uri = URI.create(referer.trim());
                if (uri.getScheme() != null && uri.getHost() != null) {
                    int port = uri.getPort();
                    return port > 0
                            ? uri.getScheme() + "://" + uri.getHost() + ":" + port
                            : uri.getScheme() + "://" + uri.getHost();
                }
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    private static String escapeHtml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
