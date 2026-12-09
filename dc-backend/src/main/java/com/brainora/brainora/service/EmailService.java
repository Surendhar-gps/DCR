package com.brainora.brainora.service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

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

    public record MailResult(boolean sent, String provider, String message) {
    }

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    @Autowired(required = false)
    private JavaMailSender mailSender;

    @Value("${spring.mail.host:}")
    private String mailHost;

    @Value("${spring.mail.username:}")
    private String mailUsername;

    @Value("${app.mail.from:noreply@doffice.local}")
    private String fromAddress;

    @Value("${app.email.provider:auto}")
    private String emailProvider;

    @Value("${app.email.api-key:}")
    private String emailApiKey;

    @Value("${app.frontend-url:http://localhost:5173}")
    private String frontendUrl;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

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
        sendHtmlEmailInternal(toEmail, recipientName, subject, heading, bodyText, ctaLabel, ctaPath, bannerColor1, bannerColor2);
    }

    public boolean sendReminderEmail(
            String toEmail,
            String userName,
            String title,
            String notes,
            int attempt,
            int total,
            String formattedWhen
    ) {
        String whenSuffix = (formattedWhen != null && !formattedWhen.isBlank()) ? " (" + formattedWhen + ")" : "";
        String text = "Reminder " + attempt + " of " + total + whenSuffix + ": " + title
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

    public MailResult sendTestEmail(String toEmail, String userName) {
        return sendHtmlEmailInternal(
                toEmail,
                userName,
                "Test Email",
                "Mail Configuration Check",
                "Your D-Office email delivery is working cleanly.",
                "Open D-Office",
                "/profile",
                null,
                null
        );
    }

    private MailResult sendHtmlEmailInternal(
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
            return new MailResult(false, "none", "Recipient email is empty.");
        }

        String fullSubject = "D-Office · " + subject;
        String html = buildHtmlTemplate(recipientName, heading, bodyText, ctaLabel, ctaPath, bannerColor1, bannerColor2);
        String resolvedProvider = emailProvider == null ? "auto" : emailProvider.trim().toLowerCase();
        boolean hasSmtp = mailSender != null && mailHost != null && !mailHost.isBlank()
                && mailUsername != null && !mailUsername.isBlank();
        boolean hasHttpApi = emailApiKey != null && !emailApiKey.isBlank();

        if ("brevo".equals(resolvedProvider) || ("resend".equals(resolvedProvider))) {
            return sendViaHttpApi(resolvedProvider, toEmail, recipientName, fullSubject, html);
        }

        if ("smtp".equals(resolvedProvider)) {
            if (!hasSmtp) {
                log.warn("Email skipped (SMTP selected but MAIL_HOST/MAIL_USERNAME empty) for to={} subject='{}'", toEmail, subject);
                return new MailResult(false, "smtp", "SMTP credentials are not configured.");
            }
            return sendViaSmtp(toEmail, fullSubject, html, subject);
        }

        // auto mode: try SMTP if configured, then fall back to HTTP API if configured (e.g. if Render blocks SMTP ports)
        if (hasSmtp) {
            MailResult smtpRes = sendViaSmtp(toEmail, fullSubject, html, subject);
            if (smtpRes.sent() || !hasHttpApi) {
                return smtpRes;
            }
            String fallbackProvider = emailApiKey.trim().startsWith("re_") ? "resend" : "brevo";
            log.info("Falling back to {} HTTP email API after SMTP failure for to={}", fallbackProvider, toEmail);
            return sendViaHttpApi(fallbackProvider, toEmail, recipientName, fullSubject, html);
        }

        if (hasHttpApi) {
            String apiProvider = emailApiKey.trim().startsWith("re_") ? "resend" : "brevo";
            return sendViaHttpApi(apiProvider, toEmail, recipientName, fullSubject, html);
        }

        log.warn("No email provider configured (SMTP and APP_EMAIL_API_KEY empty). Skipping email to {} for '{}'", toEmail, subject);
        return new MailResult(false, "none", "No SMTP or HTTP email API key configured.");
    }

    private MailResult sendViaSmtp(String toEmail, String fullSubject, String html, String shortSubject) {
        log.info("Attempting email via SMTP to={} subject='{}'", toEmail, shortSubject);
        try {
            MimeMessage mime = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mime, true, "UTF-8");
            helper.setFrom(effectiveFromAddress());
            helper.setTo(toEmail);
            helper.setSubject(fullSubject);
            helper.setText(html, true);
            mailSender.send(mime);
            log.info("Email sent successfully via SMTP to={} subject='{}'", toEmail, shortSubject);
            return new MailResult(true, "smtp", "Sent via SMTP.");
        } catch (Exception ex) {
            log.warn("Email delivery failed via SMTP to={} ({}): {}", toEmail, shortSubject, ex.getMessage());
            return new MailResult(false, "smtp", ex.getMessage());
        }
    }

    private MailResult sendViaHttpApi(String provider, String toEmail, String toName, String subject, String html) {
        if (emailApiKey == null || emailApiKey.isBlank()) {
            log.warn("Email skipped ({} selected but APP_EMAIL_API_KEY empty) to={}", provider, toEmail);
            return new MailResult(false, provider, "APP_EMAIL_API_KEY is empty.");
        }

        String from = effectiveFromAddress();
        log.info("Attempting email via {} API to={} subject='{}'", provider, toEmail, subject);
        try {
            HttpRequest req;
            if ("resend".equals(provider)) {
                String json = "{"
                        + "\"from\":" + jsonStr("D-Office <" + from + ">") + ","
                        + "\"to\":[" + jsonStr(toEmail) + "],"
                        + "\"subject\":" + jsonStr(subject) + ","
                        + "\"html\":" + jsonStr(html)
                        + "}";
                req = HttpRequest.newBuilder(URI.create("https://api.resend.com/emails"))
                        .timeout(Duration.ofSeconds(15))
                        .header("Authorization", "Bearer " + emailApiKey.trim())
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                        .build();
            } else {
                String safeRecipient = (toName == null || toName.isBlank()) ? toEmail : toName;
                String json = "{"
                        + "\"sender\":{\"name\":\"D-Office\",\"email\":" + jsonStr(from) + "},"
                        + "\"to\":[{\"email\":" + jsonStr(toEmail) + ",\"name\":" + jsonStr(safeRecipient) + "}],"
                        + "\"subject\":" + jsonStr(subject) + ","
                        + "\"htmlContent\":" + jsonStr(html)
                        + "}";
                req = HttpRequest.newBuilder(URI.create("https://api.brevo.com/v3/smtp/email"))
                        .timeout(Duration.ofSeconds(15))
                        .header("api-key", emailApiKey.trim())
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                        .build();
            }

            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                log.info("Email sent successfully via {} API (HTTP {}) to={}", provider, resp.statusCode(), toEmail);
                return new MailResult(true, provider, "Sent via " + provider + " API.");
            }
            log.warn("Email delivery failed via {} API (HTTP {}) to={}", provider, resp.statusCode(), toEmail);
            return new MailResult(false, provider, "HTTP " + resp.statusCode());
        } catch (Exception ex) {
            log.warn("Email delivery error via {} API to={}: {}", provider, toEmail, ex.getMessage());
            return new MailResult(false, provider, ex.getMessage());
        }
    }

    private String effectiveFromAddress() {
        if (fromAddress != null && !fromAddress.isBlank() && !"noreply@doffice.local".equals(fromAddress)) {
            return fromAddress.trim();
        }
        return (mailUsername != null && !mailUsername.isBlank()) ? mailUsername.trim() : "noreply@doffice.local";
    }

    private static String jsonStr(String value) {
        if (value == null) return "\"\"";
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> sb.append(c);
            }
        }
        return sb.append('"').toString();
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
