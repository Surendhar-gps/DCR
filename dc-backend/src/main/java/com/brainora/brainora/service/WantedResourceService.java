package com.brainora.brainora.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.brainora.brainora.entity.User;
import com.brainora.brainora.entity.WantedResource;
import com.brainora.brainora.repository.UserRepository;
import com.brainora.brainora.repository.WantedResourceRepository;

/**
 * "Request a resource": a student searched, found nothing, and asks for it.
 * Every other student gets a notification so someone who has the file can
 * upload it. The requester stays anonymous ("Someone").
 */
@Service
public class WantedResourceService {

    // Stops one student from flooding everybody's notifications
    private static final int MAX_REQUESTS_PER_DAY = 5;

    private final WantedResourceRepository wantedRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;

    public WantedResourceService(
            WantedResourceRepository wantedRepository,
            UserRepository userRepository,
            NotificationService notificationService
    ) {
        this.wantedRepository = wantedRepository;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
    }

    public record Command(
            String title,
            String department,
            String semester,
            String subject,
            String details
    ) {
    }

    public record Result(String message) {
    }

    // Trim, collapse spaces, cut to a maximum length. Returns null if empty.
    private static String clean(String value, int max) {

        if (value == null) {
            return null;
        }

        String text = value.trim().replaceAll("\\s+", " ");

        if (text.isEmpty()) {
            return null;
        }

        return text.length() > max ? text.substring(0, max) : text;
    }

    @Transactional
    public Result create(String email, Command command) {

        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "User not found"
                ));

        String title = clean(command == null ? null : command.title(), 150);

        if (title == null || title.length() < 3) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Please type what you are looking for (at least 3 letters)."
            );
        }

        String titleKey = title.toLowerCase(Locale.ROOT);
        LocalDateTime since = LocalDateTime.now().minusHours(24);

        if (wantedRepository.existsByRequesterIdAndTitleKeyAndCreatedAtAfter(
                user.getId(), titleKey, since)) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "You already requested this today. Everyone has been notified."
            );
        }

        if (wantedRepository.countByRequesterIdAndCreatedAtAfter(user.getId(), since)
                >= MAX_REQUESTS_PER_DAY) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "You can send up to " + MAX_REQUESTS_PER_DAY
                            + " requests a day. Please try again tomorrow."
            );
        }

        WantedResource wanted = new WantedResource();
        wanted.setRequesterId(user.getId());
        wanted.setTitle(title);
        wanted.setTitleKey(titleKey);
        wanted.setDepartment(clean(command.department(), 120));
        wanted.setSemester(clean(command.semester(), 40));
        wanted.setSubject(clean(command.subject(), 150));
        wanted.setDetails(clean(command.details(), 300));
        wantedRepository.save(wanted);

        // "Computer Science · Semester 3 · Data Structures"
        List<String> where = new ArrayList<>();

        if (wanted.getDepartment() != null) where.add(wanted.getDepartment());
        if (wanted.getSemester() != null) where.add(wanted.getSemester());
        if (wanted.getSubject() != null) where.add(wanted.getSubject());

        String place = where.isEmpty() ? "" : " (" + String.join(" · ", where) + ")";

        notificationService.notifyAllExcept(
                user.getId(),
                "RESOURCE_WANTED",
                "Someone is looking for '" + title + "'" + place
                        + " and could not find it. If you have this file, please upload it.",
                null
        );

        return new Result("Request sent. All students have been notified.");
    }
}
