package com.brainora.brainora.controller;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.service.AiDateTimeParser;
import com.brainora.brainora.service.ReminderService;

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
            Authentication authentication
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
                request.timezone()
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

    @DeleteMapping("/{id}")
    public void delete(
            @PathVariable Long id,
            Authentication authentication
    ) {
        reminderService.delete(authentication.getName(), id);
    }
}
