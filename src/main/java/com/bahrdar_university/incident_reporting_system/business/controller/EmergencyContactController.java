package com.bahrdar_university.incident_reporting_system.business.controller;

import com.bahrdar_university.incident_reporting_system.business.dto.EmergencyContactDtos.*;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.IEmergencyContactService;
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
public class EmergencyContactController {

    private final IEmergencyContactService service;

    @GetMapping("/api/emergency-contacts")
    public List<EmergencyContactDto> list(@AuthenticationPrincipal UserPrincipal principal,
                                          @RequestParam(name = "includeInactive", defaultValue = "false") boolean includeInactive) {
        boolean admin = principal != null && principal.getRole().name().equals("ADMIN");
        return service.list(includeInactive && admin);
    }

    @GetMapping("/api/admin/emergency-contacts")
    @PreAuthorize("hasRole('ADMIN')")
    public List<EmergencyContactDto> adminList() {
        return service.list(true);
    }

    @PostMapping("/api/admin/emergency-contacts")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<EmergencyContactDto> create(@AuthenticationPrincipal UserPrincipal principal,
                                                      @Valid @RequestBody EmergencyContactRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(principal, request));
    }

    @PutMapping("/api/admin/emergency-contacts/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public EmergencyContactDto update(@AuthenticationPrincipal UserPrincipal principal,
                                      @PathVariable("id") UUID id,
                                      @Valid @RequestBody EmergencyContactRequest request) {
        return service.update(principal, id, request);
    }

    @DeleteMapping("/api/admin/emergency-contacts/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal UserPrincipal principal, @PathVariable("id") UUID id) {
        service.delete(principal, id);
        return ResponseEntity.noContent().build();
    }
}
