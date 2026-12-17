package com.bahrdar_university.incident_reporting_system.business.service.impl;

import com.bahrdar_university.incident_reporting_system.business.service.interfaces.IEmailNotificationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Best-effort email notification sender for BiT UCSIRS.
 * Supports SMTP ({@code smtp}, default) as well as HTTPS providers on port 443
 * ({@code brevo}, {@code resend}, {@code webhook}) and {@code log} for networks
 * where outbound SMTP ports 465/587 are blocked by a firewall.
 */
@Service
public class EmailNotificationService implements IEmailNotificationService {

    private static final Logger log = LoggerFactory.getLogger(EmailNotificationService.class);
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    @FunctionalInterface
    interface HttpSender {
        HttpResult post(URI uri, Map<String, String> headers, String body) throws Exception;
    }

    record HttpResult(int statusCode, String body) {
    }

    private final JavaMailSender mailSender;
    private final boolean enabled;
    private final String provider;
    private final String fromAddress;
    private final String mailHost;
    private final String mailUsername;
    private final String appBaseUrl;
    private final String apiKey;
    private final String webhookUrl;
    private final HttpSender httpSender;
    private final ObjectMapper objectMapper;
    private final NotificationDeliveryTracker tracker;

    public EmailNotificationService(
            @Autowired(required = false) JavaMailSender mailSender,
            @Value("${ucsirs.mail.enabled:false}") boolean enabled,
            @Value("${ucsirs.mail.from:no-reply@bit.bdu.edu.et}") String fromAddress,
            @Value("${spring.mail.host:}") String mailHost) {
        this(mailSender, enabled, fromAddress, mailHost, "", "http://localhost:8081", null);
    }

    public EmailNotificationService(
            JavaMailSender mailSender,
            boolean enabled,
            String fromAddress,
            String mailHost,
            String mailUsername) {
        this(mailSender, enabled, fromAddress, mailHost, mailUsername, "http://localhost:8081", null);
    }

    public EmailNotificationService(
            JavaMailSender mailSender,
            boolean enabled,
            String fromAddress,
            String mailHost,
            String mailUsername,
            NotificationDeliveryTracker tracker) {
        this(mailSender, enabled, fromAddress, mailHost, mailUsername, "http://localhost:8081", tracker);
    }

    public EmailNotificationService(
            JavaMailSender mailSender,
            boolean enabled,
            String fromAddress,
            String mailHost,
            String mailUsername,
            String appBaseUrl,
            NotificationDeliveryTracker tracker) {
        this(mailSender, enabled, "smtp", fromAddress, mailHost, mailUsername, appBaseUrl,
                "", "", null, new ObjectMapper(), tracker);
    }

    public EmailNotificationService(
            JavaMailSender mailSender,
            boolean enabled,
            String provider,
            String fromAddress,
            String mailHost,
            String mailUsername,
            String appBaseUrl,
            String apiKey,
            String webhookUrl,
            HttpSender httpSender,
            ObjectMapper objectMapper,
            NotificationDeliveryTracker tracker) {
        this.mailSender = mailSender;
        this.enabled = enabled;
        this.provider = provider == null || provider.isBlank()
                ? "smtp" : provider.trim().toLowerCase(Locale.ROOT);
        this.fromAddress = fromAddress;
        this.mailHost = mailHost;
        this.mailUsername = mailUsername;
        this.appBaseUrl = normalizeBaseUrl(appBaseUrl);
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.webhookUrl = webhookUrl == null ? "" : webhookUrl.trim();
        this.httpSender = httpSender != null ? httpSender : defaultHttpSender();
        this.objectMapper = objectMapper != null ? objectMapper : new ObjectMapper();
        this.tracker = tracker;
    }

    @Autowired
    public EmailNotificationService(
            @Autowired(required = false) JavaMailSender mailSender,
            @Value("${ucsirs.mail.enabled:false}") boolean enabled,
            @Value("${ucsirs.mail.provider:smtp}") String provider,
            @Value("${ucsirs.mail.from:no-reply@bit.bdu.edu.et}") String fromAddress,
            @Value("${spring.mail.host:}") String mailHost,
            @Value("${spring.mail.username:}") String mailUsername,
            @Value("${ucsirs.app.base-url:http://localhost:8081}") String appBaseUrl,
            @Value("${ucsirs.mail.api-key:}") String apiKey,
            @Value("${ucsirs.mail.webhook-url:}") String webhookUrl,
            ObjectMapper objectMapper,
            @Autowired(required = false) NotificationDeliveryTracker tracker) {
        this(mailSender, enabled, provider, fromAddress, mailHost, mailUsername, appBaseUrl,
                apiKey, webhookUrl, null, objectMapper, tracker);
    }

    private static HttpSender defaultHttpSender() {
        HttpClient client = HttpClientSupport.newHttpClient(Duration.ofSeconds(10));
        return (uri, headers, body) -> {
            HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(15))
                    .POST(HttpRequest.BodyPublishers.ofString(body));
            headers.forEach(builder::header);
            HttpResponse<String> resp = client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            return new HttpResult(resp.statusCode(), resp.body());
        };
    }

    @Override
    public boolean isConfigured() {
        if (!enabled) {
            return false;
        }
        return switch (provider) {
            case "smtp" -> mailSender != null && mailHost != null && !mailHost.isBlank();
            case "brevo", "resend" -> !apiKey.isBlank();
            case "webhook" -> !webhookUrl.isBlank();
            case "log" -> true;
            default -> false;
        };
    }

    public String getFromAddress() {
        return resolveFromAddress();
    }

    public String getMailHost() {
        return "smtp".equals(provider) ? mailHost : ("https:" + provider);
    }

    @Override
    @Async
    public void sendIncidentAlert(String toEmail, String recipientName, String reference, String message) {
        if (toEmail == null || toEmail.isBlank()) {
            return;
        }
        if (!isConfigured()) {
            log.debug("Email alert skipped for {} ({}): mail provider '{}' is disabled or unconfigured.",
                    toEmail, reference, provider);
            record("EMAIL", toEmail, recipientName, reference, "SKIPPED", "Mail disabled or unconfigured");
            return;
        }
        boolean urgent = message != null && message.contains("[URGENT]");
        String refLabel = reference != null && !reference.isBlank() ? reference : "Campus Incident";
        String subject = (urgent ? "[BiT UCSIRS][URGENT] Alert on " : "[BiT UCSIRS] Update on ") + refLabel;
        String greeting = recipientName != null && !recipientName.isBlank() ? "Hello " + recipientName + "," : "Hello,";
        String body = greeting + "\n\n" + message
                + "\n\n--\nBahir Dar Institute of Technology (BiT) · Campus Safety & Incident Reporting System";
        try {
            deliver(toEmail, recipientName, subject, body);
            log.info("Sent email notification ({}) to {} for {}", provider, toEmail, refLabel);
            record("EMAIL", toEmail, recipientName, reference, "SENT", message);
        } catch (Exception ex) {
            log.warn("Could not send email notification to {}: {}", toEmail, ex.getMessage());
            record("EMAIL", toEmail, recipientName, reference, "FAILED", ex.getMessage());
        }
    }

    /** Sends a password reset link and OTP verification code directly to the user's email address. */
    @Override
    public boolean sendPasswordResetEmail(String toEmail, String recipientName, String resetCode,
                                          int expiryMinutes, boolean triggeredByAdmin) {
        if (toEmail == null || toEmail.isBlank()) {
            return false;
        }
        if (!isConfigured()) {
            log.warn("Password reset email NOT sent to {} because mail provider '{}' is disabled or not configured.",
                    toEmail, provider);
            record("EMAIL", toEmail, recipientName, "PASSWORD_RESET", "SKIPPED", "Mail disabled or unconfigured");
            return false;
        }
        String resetLink = buildResetLink(toEmail, resetCode);
        String subject = "[BiT UCSIRS] Password Reset Link & Verification Code";
        String greeting = recipientName != null && !recipientName.isBlank() ? "Hello " + recipientName + "," : "Hello,";
        String intro = triggeredByAdmin
                ? "An administrator has sent you a password reset request for your BiT UCSIRS account."
                : "We received a request to reset the password for your BiT UCSIRS account.";
        String body = greeting + "\n\n"
                + intro + "\n\n"
                + "Option 1 - Click the secure reset link below:\n"
                + resetLink + "\n\n"
                + "Option 2 - Enter this one-time verification code (OTP) on the Reset Password page:\n"
                + "Verification Code: " + resetCode + "\n\n"
                + "This link and code will expire in " + expiryMinutes + " minutes.\n\n"
                + "If you did not request this, you can safely ignore this email and your password will remain unchanged.\n\n"
                + "--\nBahir Dar Institute of Technology (BiT) · Campus Safety & Incident Reporting System";
        try {
            deliver(toEmail, recipientName, subject, body);
            log.info("Sent password reset email ({}) to {}", provider, toEmail);
            record("EMAIL", toEmail, recipientName, "PASSWORD_RESET", "SENT",
                    "Reset link & OTP sent (expires in " + expiryMinutes + "m)");
            return true;
        } catch (Exception ex) {
            log.error("Could not send password reset email ({}) to {}: {}", provider, toEmail, ex.getMessage(), ex);
            record("EMAIL", toEmail, recipientName, "PASSWORD_RESET", "FAILED", ex.getMessage());
            return false;
        }
    }

    /** Sends a confirmation email after the user's password has been successfully changed or reset. */
    @Override
    @Async
    public void sendPasswordChangedEmail(String toEmail, String recipientName) {
        if (toEmail == null || toEmail.isBlank()) {
            return;
        }
        if (!isConfigured()) {
            log.debug("Password changed confirmation email skipped for {}: mail provider '{}' is disabled or unconfigured.",
                    toEmail, provider);
            record("EMAIL", toEmail, recipientName, "PASSWORD_CHANGED", "SKIPPED", "Mail disabled or unconfigured");
            return;
        }
        String subject = "[BiT UCSIRS] Your Password Has Been Changed";
        String greeting = recipientName != null && !recipientName.isBlank() ? "Hello " + recipientName + "," : "Hello,";
        String body = greeting + "\n\n"
                + "Your BiT UCSIRS account password has been changed successfully on "
                + LocalDateTime.now().format(TIME_FMT) + ".\n\n"
                + "You can now sign in with your new password at: " + appBaseUrl + "/login.html\n\n"
                + "If you did not make this change, please contact BiT Campus Security / System Administration immediately.\n\n"
                + "--\nBahir Dar Institute of Technology (BiT) · Campus Safety & Incident Reporting System";
        try {
            deliver(toEmail, recipientName, subject, body);
            log.info("Sent password changed confirmation email ({}) to {}", provider, toEmail);
            record("EMAIL", toEmail, recipientName, "PASSWORD_CHANGED", "SENT", "Password change confirmation sent");
        } catch (Exception ex) {
            log.warn("Could not send password changed confirmation email to {}: {}", toEmail, ex.getMessage());
            record("EMAIL", toEmail, recipientName, "PASSWORD_CHANGED", "FAILED", ex.getMessage());
        }
    }

    private void deliver(String toEmail, String recipientName, String subject, String textBody) throws Exception {
        switch (provider) {
            case "smtp" -> {
                SimpleMailMessage mail = new SimpleMailMessage();
                mail.setFrom(resolveFromAddress());
                mail.setTo(toEmail);
                mail.setSubject(subject);
                mail.setText(textBody);
                mailSender.send(mail);
            }
            case "brevo" -> sendViaBrevo(toEmail, recipientName, subject, textBody);
            case "resend" -> sendViaResend(toEmail, subject, textBody);
            case "webhook" -> sendViaWebhook(toEmail, recipientName, subject, textBody);
            case "log" -> log.info("[EMAIL-DISPATCH] To={} Subject=\"{}\" Body=\n{}", toEmail, subject, textBody);
            default -> throw new IllegalStateException("Unsupported mail provider: " + provider);
        }
    }

    private void sendViaBrevo(String toEmail, String recipientName, String subject, String textBody) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sender", Map.of("name", "BiT UCSIRS", "email", resolveFromAddress()));
        payload.put("to", List.of(Map.of(
                "email", toEmail,
                "name", recipientName != null && !recipientName.isBlank() ? recipientName : toEmail)));
        payload.put("subject", subject);
        payload.put("textContent", textBody);

        HttpResult res = httpSender.post(
                URI.create("https://api.brevo.com/v3/smtp/email"),
                Map.of("Content-Type", "application/json", "Accept", "application/json", "api-key", apiKey),
                objectMapper.writeValueAsString(payload));
        if (res.statusCode() < 200 || res.statusCode() >= 300) {
            throw new IllegalStateException("Brevo HTTP " + res.statusCode() + ": " + res.body());
        }
    }

    private void sendViaResend(String toEmail, String subject, String textBody) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("from", resolveFromAddress());
        payload.put("to", List.of(toEmail));
        payload.put("subject", subject);
        payload.put("text", textBody);

        HttpResult res = httpSender.post(
                URI.create("https://api.resend.com/emails"),
                Map.of("Content-Type", "application/json", "Authorization", "Bearer " + apiKey),
                objectMapper.writeValueAsString(payload));
        if (res.statusCode() < 200 || res.statusCode() >= 300) {
            throw new IllegalStateException("Resend HTTP " + res.statusCode() + ": " + res.body());
        }
    }

    private void sendViaWebhook(String toEmail, String recipientName, String subject, String textBody) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("to", toEmail);
        payload.put("recipientName", recipientName != null ? recipientName : "");
        payload.put("from", resolveFromAddress());
        payload.put("subject", subject);
        payload.put("text", textBody);
        if (!apiKey.isBlank()) {
            payload.put("secret", apiKey);
        }

        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/json");
        if (!apiKey.isBlank()) {
            headers.put("Authorization", apiKey.regionMatches(true, 0, "Bearer ", 0, 7) ? apiKey : "Bearer " + apiKey);
        }
        HttpResult res = httpSender.post(URI.create(webhookUrl), headers, objectMapper.writeValueAsString(payload));
        if (res.statusCode() < 200 || res.statusCode() >= 300) {
            throw new IllegalStateException("Email webhook HTTP " + res.statusCode() + ": " + res.body());
        }
        String respBody = res.body() == null ? "" : res.body().trim();
        if (respBody.startsWith("<")) {
            throw new IllegalStateException("Email webhook returned HTML instead of JSON (check Apps Script deployment/access).");
        }
        if (respBody.startsWith("{")) {
            var json = objectMapper.readTree(respBody);
            if (json.has("ok") && !json.get("ok").asBoolean(true)) {
                throw new IllegalStateException("Email webhook error: " + json.path("error").asText(respBody));
            }
            if (json.hasNonNull("error") && !json.get("error").asText("").isBlank()) {
                throw new IllegalStateException("Email webhook error: " + json.get("error").asText());
            }
        }
    }

    private String buildResetLink(String toEmail, String resetCode) {
        return appBaseUrl + "/forgot-password.html?email="
                + URLEncoder.encode(toEmail.trim(), StandardCharsets.UTF_8)
                + "&code=" + URLEncoder.encode(resetCode != null ? resetCode.trim() : "", StandardCharsets.UTF_8);
    }

    private static String normalizeBaseUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            return "http://localhost:8081";
        }
        String trimmed = raw.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private String resolveFromAddress() {
        if (fromAddress != null && !fromAddress.isBlank()) {
            return fromAddress.trim();
        }
        if (mailUsername != null && !mailUsername.isBlank()) {
            return mailUsername.trim();
        }
        return "no-reply@bit.bdu.edu.et";
    }

    private void record(String channel, String recipient, String recipientName,
                        String reference, String status, String detail) {
        if (tracker != null) {
            tracker.record(channel, recipient, recipientName, reference, status, detail);
        }
    }
}
