package com.bahrdar_university.incident_reporting_system.business.controller;

import com.bahrdar_university.incident_reporting_system.business.dto.ResponderOpsDtos.*;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.*;
import com.bahrdar_university.incident_reporting_system.security.UserPrincipal;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@AllArgsConstructor
@RestController
public class ResponderOpsController {

    private final IResponderDeviceService deviceService;
    private final IResponderShiftService shiftService;
    private final ISafetyAnnouncementService announcementService;
    private final ISlaPolicyService slaService;

    // --- Responder Devices ---

    @GetMapping("/api/devices")
    @PreAuthorize("hasAnyRole('OFFICER','ADMIN')")
    public List<DeviceDto> myDevices(@AuthenticationPrincipal UserPrincipal principal) {
        return deviceService.myDevices(principal);
    }

    @GetMapping("/api/admin/devices")
    @PreAuthorize("hasRole('ADMIN')")
    public List<DeviceDto> allActiveDevices() {
        return deviceService.allActiveDevices();
    }

    @PostMapping("/api/devices")
    @PreAuthorize("hasAnyRole('OFFICER','ADMIN')")
    public ResponseEntity<DeviceDto> registerDevice(@AuthenticationPrincipal UserPrincipal principal,
                                                    @Valid @RequestBody DeviceRegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(deviceService.register(principal, request));
    }

    @PostMapping("/api/devices/{deviceId}/heartbeat")
    @PreAuthorize("hasAnyRole('OFFICER','ADMIN')")
    public DeviceDto heartbeat(@AuthenticationPrincipal UserPrincipal principal, @PathVariable("deviceId") UUID deviceId) {
        return deviceService.heartbeat(principal, deviceId);
    }

    @DeleteMapping("/api/devices/{deviceId}")
    @PreAuthorize("hasAnyRole('OFFICER','ADMIN')")
    public ResponseEntity<Void> deactivateDevice(@AuthenticationPrincipal UserPrincipal principal,
                                                 @PathVariable("deviceId") UUID deviceId) {
        deviceService.deactivate(principal, deviceId);
        return ResponseEntity.noContent().build();
    }

    // --- Responder Shifts ---

    @GetMapping("/api/shifts")
    @PreAuthorize("hasAnyRole('OFFICER','ADMIN')")
    public List<ShiftDto> listShifts(@AuthenticationPrincipal UserPrincipal principal) {
        return shiftService.list(principal);
    }

    @GetMapping("/api/shifts/on-duty")
    @PreAuthorize("hasAnyRole('OFFICER','ADMIN')")
    public List<ShiftDto> onDutyNow() {
        return shiftService.onDutyNow();
    }

    @PostMapping("/api/admin/shifts")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ShiftDto> scheduleShift(@AuthenticationPrincipal UserPrincipal principal,
                                                  @Valid @RequestBody ShiftRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(shiftService.schedule(principal, request));
    }

    @PatchMapping("/api/shifts/{shiftId}/status")
    @PreAuthorize("hasAnyRole('OFFICER','ADMIN')")
    public ShiftDto updateShiftStatus(@AuthenticationPrincipal UserPrincipal principal,
                                      @PathVariable("shiftId") UUID shiftId,
                                      @Valid @RequestBody ShiftStatusRequest request) {
        return shiftService.updateStatus(principal, shiftId, request);
    }

    // --- Safety Announcements ---

    @GetMapping("/api/announcements")
    public List<AnnouncementDto> announcements(@AuthenticationPrincipal UserPrincipal principal) {
        return announcementService.visibleFor(principal);
    }

    @GetMapping("/api/admin/announcements")
    @PreAuthorize("hasRole('ADMIN')")
    public List<AnnouncementDto> adminAnnouncements() {
        return announcementService.listAll();
    }

    @PostMapping("/api/admin/announcements")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<AnnouncementDto> createAnnouncement(@AuthenticationPrincipal UserPrincipal principal,
                                                              @Valid @RequestBody AnnouncementRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(announcementService.create(principal, request));
    }

    @PutMapping("/api/admin/announcements/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public AnnouncementDto updateAnnouncement(@AuthenticationPrincipal UserPrincipal principal,
                                              @PathVariable("id") UUID id,
                                              @Valid @RequestBody AnnouncementRequest request) {
        return announcementService.update(principal, id, request);
    }

    @DeleteMapping("/api/admin/announcements/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deleteAnnouncement(@AuthenticationPrincipal UserPrincipal principal,
                                                   @PathVariable("id") UUID id) {
        announcementService.delete(principal, id);
        return ResponseEntity.noContent().build();
    }

    // --- SLA Policies ---

    @GetMapping("/api/admin/sla-policies")
    @PreAuthorize("hasRole('ADMIN')")
    public List<SlaPolicyDto> listSlaPolicies() {
        return slaService.listAll();
    }

    @PostMapping("/api/admin/sla-policies")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<SlaPolicyDto> createSlaPolicy(@AuthenticationPrincipal UserPrincipal principal,
                                                        @Valid @RequestBody SlaPolicyRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(slaService.create(principal, request));
    }

    @PutMapping("/api/admin/sla-policies/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public SlaPolicyDto updateSlaPolicy(@AuthenticationPrincipal UserPrincipal principal,
                                        @PathVariable("id") UUID id,
                                        @Valid @RequestBody SlaPolicyRequest request) {
        return slaService.update(principal, id, request);
    }

    @DeleteMapping("/api/admin/sla-policies/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deleteSlaPolicy(@AuthenticationPrincipal UserPrincipal principal,
                                                @PathVariable("id") UUID id) {
        slaService.delete(principal, id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/admin/sla-policies/breaches")
    @PreAuthorize("hasRole('ADMIN')")
    public List<IncidentSlaStatusDto> breachedIncidents() {
        return slaService.findBreachedIncidents();
    }

    @GetMapping("/api/incidents/{incidentId}/sla")
    @PreAuthorize("hasAnyRole('OFFICER','ADMIN')")
    public IncidentSlaStatusDto incidentSla(@AuthenticationPrincipal UserPrincipal principal,
                                            @PathVariable("incidentId") UUID incidentId) {
        return slaService.evaluateIncident(principal, incidentId);
    }
}
