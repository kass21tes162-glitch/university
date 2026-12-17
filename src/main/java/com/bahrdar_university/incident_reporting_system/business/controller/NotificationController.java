package com.bahrdar_university.incident_reporting_system.business.controller;

import com.bahrdar_university.incident_reporting_system.business.dto.NotificationDtos.NotificationDto;
import com.bahrdar_university.incident_reporting_system.business.dto.NotificationDtos.UnreadCount;
import com.bahrdar_university.incident_reporting_system.business.dto.PageResponse;
import com.bahrdar_university.incident_reporting_system.business.service.impl.EmailNotificationService;
import com.bahrdar_university.incident_reporting_system.business.service.impl.NotificationDeliveryTracker;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.IEmailNotificationService;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.INotificationService;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.ISmsNotificationService;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.ISmsNotificationService.SmsDeliveryResult;
import com.bahrdar_university.incident_reporting_system.security.UserPrincipal;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@RestController
public class NotificationController {

    private final INotificationService service;
    private final IEmailNotificationService emailService;
    private final ISmsNotificationService smsService;
    private final NotificationDeliveryTracker deliveryTracker;
    private final String defaultSmsRecipient;

    public NotificationController(INotificationService service) {
        this(service, null, null, null, "");
    }

    @Autowired
    public NotificationController(
            INotificationService service,
            @Autowired(required = false) IEmailNotificationService emailService,
            @Autowired(required = false) ISmsNotificationService smsService,
            @Autowired(required = false) NotificationDeliveryTracker deliveryTracker,
            @Value("${ucsirs.sms.alert-recipients:}") String alertRecipients) {
        this.service = service;
        this.emailService = emailService;
        this.smsService = smsService;
        this.deliveryTracker = deliveryTracker;
        this.defaultSmsRecipient = firstRecipient(alertRecipients);
    }
    @GetMapping("/api/notifications")
    public PageResponse<NotificationDto> list(@AuthenticationPrincipal UserPrincipal principal,
                                              @RequestParam(name = "unreadOnly", defaultValue = "false") boolean unreadOnly,
                                              @RequestParam(name = "page", defaultValue = "0") int page,
                                              @RequestParam(name = "size", defaultValue = "10") int size) {
        return service.list(principal.getId(), unreadOnly, page, size);
    }

    @GetMapping("/api/notifications/unread-count")
    public UnreadCount unreadCount(@AuthenticationPrincipal UserPrincipal principal) {
        return service.unreadCount(principal.getId());
    }

    @PostMapping("/api/notifications/{id}/read")
    public NotificationDto markRead(@AuthenticationPrincipal UserPrincipal principal,
                                    @PathVariable("id") UUID id) {
        return service.markRead(principal.getId(), id);
    }

    @PostMapping("/api/notifications/read-all")
    public ResponseEntity<Void> markAllRead(@AuthenticationPrincipal UserPrincipal principal) {
        service.markAllRead(principal.getId());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/api/notifications/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal UserPrincipal principal,
                                       @PathVariable("id") UUID id) {
        service.delete(principal.getId(), id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/api/notifications")
    public ResponseEntity<Void> deleteAll(@AuthenticationPrincipal UserPrincipal principal) {
        service.deleteAll(principal.getId());
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/admin/notifications/channels")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Object> channelStatus() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("emailConfigured", emailService != null && emailService.isConfigured());
        if (emailService instanceof EmailNotificationService impl) {
            out.put("emailFrom", impl.getFromAddress());
            out.put("emailHost", impl.getMailHost());
        }
        out.put("smsConfigured", smsService != null && smsService.isConfigured());
        out.put("smsProvider", smsService != null ? smsService.providerName() : "none");
        out.put("smsDefaultRecipient", defaultSmsRecipient);
        out.put("recentDeliveries", deliveryTracker != null ? deliveryTracker.recent(40) : java.util.List.of());
        return out;
    }

    @PostMapping("/api/admin/notifications/test-sms")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<SmsDeliveryResult> sendTestSms(@RequestBody(required = false) Map<String, String> body) {
        if (smsService == null) {
            return ResponseEntity.badRequest().body(
                    new SmsDeliveryResult(false, "SKIPPED", "none", "", "SMS service is not available."));
        }
        String to = body != null && body.get("to") != null && !body.get("to").isBlank()
                ? body.get("to").trim()
                : defaultSmsRecipient;
        if (to == null || to.isBlank()) {
            return ResponseEntity.badRequest().body(
                    new SmsDeliveryResult(false, "FAILED", smsService.providerName(), "",
                            "Provide a recipient phone number (max 12 digits)."));
        }
        SmsDeliveryResult result = smsService.sendSmsSync(
                to, "Campus Security Admin", "TEST-SMS",
                "Test alert from BiT UCSIRS. SMS delivery is operational.");
        if (result.sent()) {
            return ResponseEntity.ok(result);
        }
        return ResponseEntity.unprocessableEntity().body(result);
    }

    private static String firstRecipient(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        for (String part : raw.split(",")) {
            if (!part.isBlank()) {
                return part.trim();
            }
        }
        return "";
    }
}
