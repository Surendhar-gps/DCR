package com.brainora.brainora.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    @Autowired(required = false)
    private JavaMailSender mailSender;

    @Value("${spring.mail.host:}")
    private String mailHost;

    @Value("${app.mail.from:noreply@recile.local}")
    private String fromAddress;

    public boolean sendReminderEmail(String toEmail, String userName, String title, String notes, int attempt, int total) {
        if (mailSender == null || mailHost == null || mailHost.isBlank()) {
            log.info("SMTP not configured (MAIL_HOST empty). Skipping email reminder to {} for '{}'", toEmail, title);
            return false;
        }

        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(fromAddress);
            message.setTo(toEmail);
            message.setSubject("Reminder (" + attempt + "/" + total + "): " + title);
            message.setText(
                    "Hi " + (userName == null ? "there" : userName) + ",\n\n"
                            + "This is reminder " + attempt + " of " + total + " for:\n"
                            + title + "\n"
                            + (notes != null && !notes.isBlank() ? "\nNotes: " + notes + "\n" : "")
                            + "\n— D- Office"
            );
            mailSender.send(message);
            return true;
        } catch (Exception ex) {
            log.warn("Failed to send reminder email to {}: {}", toEmail, ex.getMessage());
            return false;
        }
    }
}
