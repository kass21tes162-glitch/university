package com.bahrdar_university.incident_reporting_system.business.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.net.URI;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class EmailNotificationServiceTest {

    @Mock
    private JavaMailSender mailSender;

    @Test
    void sendsPasswordResetEmailUsingConfiguredAdminSender() {
        EmailNotificationService service = new EmailNotificationService(
                mailSender, true, "admin.support@gmail.com", "smtp.gmail.com", "admin.support@gmail.com");

        boolean sent = service.sendPasswordResetEmail(
                "user@gmail.com", "Abebe Kebede", "482915", 15, true);

        assertThat(sent).isTrue();
        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());
        SimpleMailMessage msg = captor.getValue();
        assertThat(msg.getFrom()).isEqualTo("admin.support@gmail.com");
        assertThat(msg.getTo()).containsExactly("user@gmail.com");
        assertThat(msg.getSubject()).contains("Password Reset");
        assertThat(msg.getText())
                .contains("482915")
                .contains("15 minutes")
                .contains("http://localhost:8081/forgot-password.html?email=user%40gmail.com&code=482915");
    }

    @Test
    void returnsFalseWhenSmtpIsDisabled() {
        EmailNotificationService service = new EmailNotificationService(
                mailSender, false, "", "", "");

        assertThat(service.isConfigured()).isFalse();
        assertThat(service.sendPasswordResetEmail("user@gmail.com", "Abebe", "123456", 15, false)).isFalse();
    }

    @Test
    void sendsUrgentIncidentAlertWithUrgentSubjectTagAndRecordsDelivery() {
        NotificationDeliveryTracker tracker = new NotificationDeliveryTracker();
        EmailNotificationService service = new EmailNotificationService(
                mailSender, true, "admin.support@gmail.com", "smtp.gmail.com", "admin.support@gmail.com", tracker);

        service.sendIncidentAlert("admin@bdu.edu.et", "Campus Admin", "INC-000055",
                "[URGENT] New incident INC-000055 needs immediate review.");

        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());
        SimpleMailMessage msg = captor.getValue();
        assertThat(msg.getSubject()).isEqualTo("[BiT UCSIRS][URGENT] Alert on INC-000055");
        assertThat(msg.getText()).contains("Hello Campus Admin,").contains("INC-000055");
        assertThat(tracker.recent(5)).hasSize(1);
        assertThat(tracker.recent(5).getFirst().status()).isEqualTo("SENT");
    }

    @Test
    void sendsPasswordChangedConfirmationEmailAndRecordsDelivery() {
        NotificationDeliveryTracker tracker = new NotificationDeliveryTracker();
        EmailNotificationService service = new EmailNotificationService(
                mailSender, true, "admin.support@gmail.com", "smtp.gmail.com",
                "admin.support@gmail.com", "https://campus.bit.edu.et", tracker);

        service.sendPasswordChangedEmail("user@gmail.com", "Abebe Kebede");

        ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(captor.capture());
        SimpleMailMessage msg = captor.getValue();
        assertThat(msg.getTo()).containsExactly("user@gmail.com");
        assertThat(msg.getSubject()).contains("Your Password Has Been Changed");
        assertThat(msg.getText())
                .contains("Hello Abebe Kebede,")
                .contains("changed successfully")
                .contains("https://campus.bit.edu.et/login.html");
        assertThat(tracker.recent(5).getFirst().reference()).isEqualTo("PASSWORD_CHANGED");
        assertThat(tracker.recent(5).getFirst().status()).isEqualTo("SENT");
    }

    @Test
    void sendsPasswordResetOverHttpsBrevoWhenSmtpIsBlocked() {
        AtomicReference<URI> capturedUri = new AtomicReference<>();
        AtomicReference<Map<String, String>> capturedHeaders = new AtomicReference<>();
        AtomicReference<String> capturedBody = new AtomicReference<>();

        EmailNotificationService.HttpSender sender = (uri, headers, body) -> {
            capturedUri.set(uri);
            capturedHeaders.set(headers);
            capturedBody.set(body);
            return new EmailNotificationService.HttpResult(201, "{\"messageId\":\"123\"}");
        };

        NotificationDeliveryTracker tracker = new NotificationDeliveryTracker();
        EmailNotificationService service = new EmailNotificationService(
                null, true, "brevo", "kass21tes16.2@gmail.com", "", "",
                "http://localhost:8081", "xkeysib-test-key", "",
                sender, new ObjectMapper(), tracker);

        assertThat(service.isConfigured()).isTrue();
        boolean sent = service.sendPasswordResetEmail("kass21tes16@gmail.com", "Kassa", "654321", 15, false);

        assertThat(sent).isTrue();
        assertThat(capturedUri.get().toString()).isEqualTo("https://api.brevo.com/v3/smtp/email");
        assertThat(capturedHeaders.get()).containsEntry("api-key", "xkeysib-test-key");
        assertThat(capturedBody.get()).contains("654321").contains("forgot-password.html");
        assertThat(tracker.recent(5).getFirst().status()).isEqualTo("SENT");
    }

    @Test
    void sendsPasswordChangedEmailViaWebhookWithSecret() {
        AtomicReference<URI> capturedUri = new AtomicReference<>();
        AtomicReference<String> capturedBody = new AtomicReference<>();

        EmailNotificationService.HttpSender sender = (uri, headers, body) -> {
            capturedUri.set(uri);
            capturedBody.set(body);
            return new EmailNotificationService.HttpResult(200, "{\"ok\":true}");
        };

        NotificationDeliveryTracker tracker = new NotificationDeliveryTracker();
        EmailNotificationService service = new EmailNotificationService(
                null, true, "webhook", "kass21tes16.2@gmail.com", "", "",
                "http://localhost:8081", "my-secret", "https://script.google.com/macros/s/test/exec",
                sender, new ObjectMapper(), tracker);

        assertThat(service.isConfigured()).isTrue();
        service.sendPasswordChangedEmail("kass21tes16@gmail.com", "Kassa");

        assertThat(capturedUri.get().toString()).isEqualTo("https://script.google.com/macros/s/test/exec");
        assertThat(capturedBody.get())
                .contains("\"secret\":\"my-secret\"")
                .contains("\"to\":\"kass21tes16@gmail.com\"")
                .contains("Your Password Has Been Changed");
        assertThat(tracker.recent(5).getFirst().status()).isEqualTo("SENT");
    }

    @Test
    void marksWebhookDeliveryFailedOnHtmlOrJsonErrorResponse() {
        EmailNotificationService.HttpSender htmlSender = (uri, headers, body) ->
                new EmailNotificationService.HttpResult(200, "<!DOCTYPE html><html><title>Error</title></html>");
        NotificationDeliveryTracker tracker1 = new NotificationDeliveryTracker();
        EmailNotificationService htmlSvc = new EmailNotificationService(
                null, true, "webhook", "kass21tes16.2@gmail.com", "", "",
                "http://localhost:8081", "my-secret", "https://script.google.com/macros/s/test/exec",
                htmlSender, new ObjectMapper(), tracker1);
        htmlSvc.sendIncidentAlert("admin@bdu.edu.et", "Admin", "INC-000032", "[URGENT] Test");
        assertThat(tracker1.recent(5).getFirst().status()).isEqualTo("FAILED");
        assertThat(tracker1.recent(5).getFirst().detail()).contains("HTML");

        EmailNotificationService.HttpSender jsonErrSender = (uri, headers, body) ->
                new EmailNotificationService.HttpResult(200, "{\"ok\":false,\"error\":\"Invalid secret\"}");
        NotificationDeliveryTracker tracker2 = new NotificationDeliveryTracker();
        EmailNotificationService jsonSvc = new EmailNotificationService(
                null, true, "webhook", "kass21tes16.2@gmail.com", "", "",
                "http://localhost:8081", "wrong-secret", "https://script.google.com/macros/s/test/exec",
                jsonErrSender, new ObjectMapper(), tracker2);
        jsonSvc.sendIncidentAlert("admin@bdu.edu.et", "Admin", "INC-000032", "[URGENT] Test");
        assertThat(tracker2.recent(5).getFirst().status()).isEqualTo("FAILED");
        assertThat(tracker2.recent(5).getFirst().detail()).contains("Invalid secret");
    }
}
