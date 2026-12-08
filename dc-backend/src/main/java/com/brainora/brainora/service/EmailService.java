package com.brainora.brainora.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

import jakarta.mail.internet.MimeMessage;

@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    @Autowired(required = false)
    private JavaMailSender mailSender;

    @Value("${spring.mail.host:}")
    private String mailHost;

    @Value("${spring.mail.username:}")
    private String mailUsername;

    @Value("${app.mail.from:noreply@doffice.local}")
    private String fromAddress;

    @Value("${app.frontend-url:http://localhost:5173}")
    private String frontendUrl;

    @Async
    public void sendHtmlEmail(
            String toEmail,
            String recipientName,
            String subject,
            String heading,
            String bodyText,
            String ctaLabel,
            String ctaPath
    ) {
        sendHtmlEmail(toEmail, recipientName, subject, heading, bodyText, ctaLabel, ctaPath, null, null);
    }

    @Async
    public void sendHtmlEmail(
            String toEmail,
            String recipientName,
            String subject,
            String heading,
            String bodyText,
            String ctaLabel,
            String ctaPath,
            String bannerColor1,
            String bannerColor2
    ) {
        if (toEmail == null || toEmail.isBlank()) {
            return;
        }
        if (mailSender == null || mailHost == null || mailHost.isBlank()
                || mailUsername == null || mailUsername.isBlank()) {
            log.warn("SMTP not configured (MAIL_HOST / MAIL_USERNAME empty). Skipping email to {} for '{}'", toEmail, subject);
            return;
        }

        try {
            MimeMessage mime = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mime, true, "UTF-8");
            helper.setFrom(fromAddress == null || fromAddress.isBlank() ? mailUsername : fromAddress);
            helper.setTo(toEmail);
            helper.setSubject("D-Office · " + subject);
            helper.setText(buildHtmlTemplate(recipientName, heading, bodyText, ctaLabel, ctaPath, bannerColor1, bannerColor2), true);
            mailSender.send(mime);
        } catch (Exception ex) {
            log.warn("Failed to send email to {} ({}): {}", toEmail, subject, ex.getMessage());
        }
    }

    public boolean sendReminderEmail(String toEmail, String userName, String title, String notes, int attempt, int total) {
        String text = "This is reminder " + attempt + " of " + total + " for: " + title
                + (notes != null && !notes.isBlank() ? " — " + notes : "");
        sendHtmlEmail(
                toEmail,
                userName,
                "Reminder (" + attempt + "/" + total + "): " + title,
                "Scheduled Reminder",
                text,
                "Open Reminders",
                "/reminders"
        );
        return true;
    }

    private String buildHtmlTemplate(
            String recipientName,
            String heading,
            String bodyText,
            String ctaLabel,
            String ctaPath,
            String bannerColor1,
            String bannerColor2
    ) {
        String safeName = HtmlUtils.htmlEscape(recipientName == null || recipientName.isBlank() ? "there" : recipientName);
        String safeHeading = HtmlUtils.htmlEscape(heading == null ? "Notification" : heading);
        String safeBody = HtmlUtils.htmlEscape(bodyText == null ? "" : bodyText);
        String safeCta = HtmlUtils.htmlEscape(ctaLabel == null || ctaLabel.isBlank() ? "Open D-Office" : ctaLabel);
        String baseUrl = frontendUrl == null ? "http://localhost:5173" : frontendUrl.replaceAll("/+$", "");
        String path = ctaPath == null || ctaPath.isBlank() ? "/" : (ctaPath.startsWith("/") ? ctaPath : "/" + ctaPath);
        String fullUrl = HtmlUtils.htmlEscape(baseUrl + path);

        String c1 = (bannerColor1 != null && bannerColor1.matches("^#[0-9a-fA-F]{6}$")) ? bannerColor1 : "#0f172a";
        String c2 = (bannerColor2 != null && bannerColor2.matches("^#[0-9a-fA-F]{6}$")) ? bannerColor2 : c1;
        String headerBg = c1.equals(c2) ? c1 : ("linear-gradient(135deg, " + c1 + ", " + c2 + ")");

        return """
                <!doctype html>
                <html>
                  <body style="margin:0;padding:24px;background:#f8fafc;font-family:Inter,-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;color:#0f172a;">
                    <table role="presentation" width="100%%" cellspacing="0" cellpadding="0" style="max-width:560px;margin:0 auto;background:#ffffff;border:1px solid #e2e8f0;border-radius:14px;overflow:hidden;">
                      <tr>
                        <td style="padding:22px 26px;background:%s;background-color:%s;color:#ffffff;font-size:18px;font-weight:700;letter-spacing:-0.02em;">
                          D-Office
                        </td>
                      </tr>
                      <tr>
                        <td style="padding:26px;">
                          <h2 style="margin:0 0 10px;font-size:20px;line-height:1.3;color:#0f172a;">%s</h2>
                          <p style="margin:0 0 12px;font-size:15px;line-height:1.6;color:#334155;">Hi %s,</p>
                          <p style="margin:0 0 22px;font-size:15px;line-height:1.6;color:#334155;">%s</p>
                          <a href="%s" style="display:inline-block;padding:11px 20px;background:#2563eb;color:#ffffff;text-decoration:none;font-weight:600;font-size:14px;border-radius:8px;">%s</a>
                        </td>
                      </tr>
                      <tr>
                        <td style="padding:14px 26px;border-top:1px solid #e2e8f0;font-size:12px;color:#64748b;">
                          Sent by D-Office · You received this because of activity in your workspace.
                        </td>
                      </tr>
                    </table>
                  </body>
                </html>
                """.formatted(headerBg, c1, safeHeading, safeName, safeBody, fullUrl, safeCta);
    }
}
