package com.brainora.brainora.service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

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

    @Value("${app.cors.allowed-origins:http://localhost:5173}")
    private String corsAllowedOrigins;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public String resolveFrontendBaseUrl(String preferredOrigin) {
        String cleanPreferred = cleanUrl(preferredOrigin);
        if (cleanPreferred != null && !isLocalhostUrl(cleanPreferred)) {
            return cleanPreferred;
        }
        String cleanConfigured = cleanUrl(frontendUrl);
        if (cleanConfigured != null && !isLocalhostUrl(cleanConfigured)) {
            return cleanConfigured;
        }
        if (corsAllowedOrigins != null) {
            for (String raw : corsAllowedOrigins.split(",")) {
                String candidate = cleanUrl(raw);
                if (candidate != null && !candidate.contains("*") && !isLocalhostUrl(candidate)) {
                    return candidate;
                }
            }
        }
        if (cleanPreferred != null) {
            return cleanPreferred;
        }
        return cleanConfigured != null ? cleanConfigured : "http://localhost:5173";
    }

    private static String cleanUrl(String url) {
        if (url == null) return null;
        String trimmed = url.trim().replaceAll("/+$", "");
        if (trimmed.isEmpty() || !(trimmed.startsWith("http://") || trimmed.startsWith("https://"))) {
            return null;
        }
        return trimmed;
    }

    private static boolean isLocalhostUrl(String url) {
        String lower = url.toLowerCase();
        return lower.contains("://localhost") || lower.contains("://127.0.0.1");
    }

    @Async("notificationTaskExecutor")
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

    @Async("notificationTaskExecutor")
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
        String baseUrl = resolveFrontendBaseUrl(null);
        String html = buildHtmlTemplate(
                recipientName, heading, bodyText, ctaLabel, ctaPath,
                null, null, bannerColor1, bannerColor2, baseUrl
        );
        String plain = buildPlainText(recipientName, heading, bodyText, ctaLabel, ctaPath, null, null, baseUrl);
        sendEmailPayload(toEmail, recipientName, subject, html, plain);
    }

    public MailResult sendReminderEmailSync(
            String toEmail,
            String userName,
            String title,
            String notes,
            int attempt,
            int total,
            String formattedWhen,
            String preferredFrontendUrl,
            String doneToken
    ) {
        String whenSuffix = (formattedWhen != null && !formattedWhen.isBlank()) ? " · Scheduled: " + formattedWhen : "";
        String body = "Reminder " + attempt + " of " + total + whenSuffix + "\n"
                + title
                + (notes != null && !notes.isBlank() ? "\nNotes: " + notes : "");
        String subject = "Reminder (" + attempt + "/" + total + "): " + title;
        String baseUrl = resolveFrontendBaseUrl(preferredFrontendUrl);
        String donePath = (doneToken != null && !doneToken.isBlank())
                ? "/reminders/done?token=" + doneToken
                : null;

        String html = buildHtmlTemplate(
                userName,
                "Scheduled Reminder (" + attempt + "/" + total + ")",
                body,
                "Open Reminders",
                "/reminders",
                "Mark as done",
                donePath,
                null,
                null,
                baseUrl
        );
        String plain = buildPlainText(
                userName,
                "Scheduled Reminder (" + attempt + "/" + total + ")",
                body,
                "Open Reminders",
                "/reminders",
                "Mark as done",
                donePath,
                baseUrl
        );
        return sendEmailPayload(toEmail, userName, subject, html, plain);
    }

    public MailResult sendTestEmail(String toEmail, String userName) {
        String baseUrl = resolveFrontendBaseUrl(null);
        String body = "Your D-Office email delivery is working cleanly.";
        String html = buildHtmlTemplate(userName, "Mail Configuration Check", body, "Open D-Office", "/profile", null, null, null, null, baseUrl);
        String plain = buildPlainText(userName, "Mail Configuration Check", body, "Open D-Office", "/profile", null, null, baseUrl);
        return sendEmailPayload(toEmail, userName, "Test Email", html, plain);
    }

    private MailResult sendEmailPayload(
            String toEmail,
            String recipientName,
            String shortSubject,
            String html,
            String plainText
    ) {
        if (toEmail == null || toEmail.isBlank()) {
            return new MailResult(false, "none", "Recipient email is empty.");
        }

        String fullSubject = "D-Office · " + shortSubject;
        String resolvedProvider = emailProvider == null ? "auto" : emailProvider.trim().toLowerCase();
        boolean hasSmtp = mailSender != null && mailHost != null && !mailHost.isBlank()
                && mailUsername != null && !mailUsername.isBlank();
        boolean hasHttpApi = emailApiKey != null && !emailApiKey.isBlank();

        if ("brevo".equals(resolvedProvider) || "resend".equals(resolvedProvider)) {
            return sendViaHttpApi(resolvedProvider, toEmail, recipientName, fullSubject, html, plainText);
        }

        if ("smtp".equals(resolvedProvider)) {
            if (!hasSmtp) {
                log.warn("Email skipped (SMTP selected but MAIL_HOST/MAIL_USERNAME empty) for to={} subject='{}'", toEmail, shortSubject);
                return new MailResult(false, "smtp", "SMTP credentials are not configured.");
            }
            return sendViaSmtp(toEmail, fullSubject, html, plainText, shortSubject);
        }

        if (hasSmtp) {
            MailResult smtpRes = sendViaSmtp(toEmail, fullSubject, html, plainText, shortSubject);
            if (smtpRes.sent() || !hasHttpApi) {
                return smtpRes;
            }
            String fallbackProvider = emailApiKey.trim().startsWith("re_") ? "resend" : "brevo";
            log.info("Falling back to {} HTTP email API after SMTP failure for to={}", fallbackProvider, toEmail);
            return sendViaHttpApi(fallbackProvider, toEmail, recipientName, fullSubject, html, plainText);
        }

        if (hasHttpApi) {
            String apiProvider = emailApiKey.trim().startsWith("re_") ? "resend" : "brevo";
            return sendViaHttpApi(apiProvider, toEmail, recipientName, fullSubject, html, plainText);
        }

        log.warn("No email provider configured (SMTP and APP_EMAIL_API_KEY empty). Skipping email to {} for '{}'", toEmail, shortSubject);
        return new MailResult(false, "none", "No SMTP or HTTP email API key configured.");
    }

    private MailResult sendViaSmtp(
            String toEmail,
            String fullSubject,
            String html,
            String plainText,
            String shortSubject
    ) {
        log.info("Attempting email via SMTP to={} subject='{}'", toEmail, shortSubject);
        try {
            MimeMessage mime = mailSender.createMimeMessage();
            String from = effectiveFromAddress();
            MimeMessageHelper helper = new MimeMessageHelper(mime, true, "UTF-8");
            helper.setFrom(from, "D-Office");
            helper.setReplyTo(from);
            helper.setTo(toEmail);
            helper.setSubject(fullSubject);
            helper.setText(plainText, html);
            // Unique reference header prevents mail clients from folding separate reminder repeats into stale threads
            mime.setHeader("X-Entity-Ref-ID", UUID.randomUUID().toString());
            mime.setHeader("Auto-Submitted", "auto-generated");
            mailSender.send(mime);
            log.info("Email sent successfully via SMTP to={} subject='{}'", toEmail, shortSubject);
            return new MailResult(true, "smtp", "Sent via SMTP.");
        } catch (Exception ex) {
            log.warn("Email delivery failed via SMTP to={} ({}): {}", toEmail, shortSubject, ex.getMessage());
            return new MailResult(false, "smtp", ex.getMessage());
        }
    }

    private MailResult sendViaHttpApi(
            String provider,
            String toEmail,
            String toName,
            String subject,
            String html,
            String plainText
    ) {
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
                        + "\"reply_to\":" + jsonStr(from) + ","
                        + "\"to\":[" + jsonStr(toEmail) + "],"
                        + "\"subject\":" + jsonStr(subject) + ","
                        + "\"text\":" + jsonStr(plainText) + ","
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
                        + "\"replyTo\":{\"name\":\"D-Office\",\"email\":" + jsonStr(from) + "},"
                        + "\"to\":[{\"email\":" + jsonStr(toEmail) + ",\"name\":" + jsonStr(safeRecipient) + "}],"
                        + "\"subject\":" + jsonStr(subject) + ","
                        + "\"textContent\":" + jsonStr(plainText) + ","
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

    private static String buildPlainText(
            String recipientName,
            String heading,
            String bodyText,
            String ctaLabel,
            String ctaPath,
            String secondaryLabel,
            String secondaryPath,
            String baseUrl
    ) {
        String name = (recipientName == null || recipientName.isBlank()) ? "there" : recipientName;
        StringBuilder sb = new StringBuilder();
        sb.append("D-Office · ").append(heading == null ? "Notification" : heading).append("\n\n");
        sb.append("Hi ").append(name).append(",\n\n");
        sb.append(bodyText == null ? "" : bodyText).append("\n\n");
        if (ctaPath != null && !ctaPath.isBlank()) {
            String path = ctaPath.startsWith("/") ? ctaPath : "/" + ctaPath;
            sb.append(ctaLabel == null || ctaLabel.isBlank() ? "Open D-Office" : ctaLabel)
                    .append(": ").append(baseUrl).append(path).append("\n");
        }
        if (secondaryPath != null && !secondaryPath.isBlank()) {
            String path = secondaryPath.startsWith("/") ? secondaryPath : "/" + secondaryPath;
            sb.append(secondaryLabel == null || secondaryLabel.isBlank() ? "Action" : secondaryLabel)
                    .append(": ").append(baseUrl).append(path).append("\n");
        }
        return sb.toString();
    }

    private String buildHtmlTemplate(
            String recipientName,
            String heading,
            String bodyText,
            String ctaLabel,
            String ctaPath,
            String secondaryLabel,
            String secondaryPath,
            String bannerColor1,
            String bannerColor2,
            String baseUrl
    ) {
        String safeName = HtmlUtils.htmlEscape(recipientName == null || recipientName.isBlank() ? "there" : recipientName);
        String safeHeading = HtmlUtils.htmlEscape(heading == null ? "Notification" : heading);
        String safeBody = HtmlUtils.htmlEscape(bodyText == null ? "" : bodyText).replace("\n", "<br/>");
        String safeCta = HtmlUtils.htmlEscape(ctaLabel == null || ctaLabel.isBlank() ? "Open D-Office" : ctaLabel);
        String path = ctaPath == null || ctaPath.isBlank() ? "/" : (ctaPath.startsWith("/") ? ctaPath : "/" + ctaPath);
        String fullUrl = HtmlUtils.htmlEscape(baseUrl + path);

        String secondaryBtn = "";
        if (secondaryPath != null && !secondaryPath.isBlank() && secondaryLabel != null && !secondaryLabel.isBlank()) {
            String sPath = secondaryPath.startsWith("/") ? secondaryPath : "/" + secondaryPath;
            String sUrl = HtmlUtils.htmlEscape(baseUrl + sPath);
            String sText = HtmlUtils.htmlEscape(secondaryLabel);
            secondaryBtn = " <a href=\"" + sUrl + "\" style=\"display:inline-block;margin-left:8px;padding:11px 18px;background:#16a34a;color:#ffffff;text-decoration:none;font-weight:600;font-size:14px;border-radius:8px;\">" + sText + "</a>";
        }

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
                          <div>
                            <a href="%s" style="display:inline-block;padding:11px 20px;background:#2563eb;color:#ffffff;text-decoration:none;font-weight:600;font-size:14px;border-radius:8px;">%s</a>%s
                          </div>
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
                """.formatted(headerBg, c1, safeHeading, safeName, safeBody, fullUrl, safeCta, secondaryBtn);
    }
}
