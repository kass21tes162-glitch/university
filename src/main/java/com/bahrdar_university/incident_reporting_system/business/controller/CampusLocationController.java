package com.bahrdar_university.incident_reporting_system.business.controller;

import com.bahrdar_university.incident_reporting_system.business.dto.CampusLocationDtos.*;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.ICampusLocationService;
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
public class CampusLocationController {

    private final ICampusLocationService service;

    @GetMapping("/api/campus-locations")
    public List<CampusLocationDto> list(@AuthenticationPrincipal UserPrincipal principal,
                                        @RequestParam(name = "includeInactive", defaultValue = "false") boolean includeInactive) {
        boolean admin = principal != null && principal.getRole().name().equals("ADMIN");
        return service.list(includeInactive && admin);
    }

    @GetMapping("/api/campus-locations/nearest")
    public NearestLocationDto nearest(@RequestParam("latitude") double latitude, @RequestParam("longitude") double longitude) {
        return service.findNearest(latitude, longitude);
    }

    @GetMapping("/api/admin/campus-locations")
    @PreAuthorize("hasRole('ADMIN')")
    public List<CampusLocationDto> adminList() {
        return service.list(true);
    }

    @PostMapping("/api/admin/campus-locations")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<CampusLocationDto> create(@AuthenticationPrincipal UserPrincipal principal,
                                                    @Valid @RequestBody CampusLocationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(principal, request));
    }

    @PutMapping("/api/admin/campus-locations/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public CampusLocationDto update(@AuthenticationPrincipal UserPrincipal principal,
                                    @PathVariable("id") UUID id,
                                    @Valid @RequestBody CampusLocationRequest request) {
        return service.update(principal, id, request);
    }

    @DeleteMapping("/api/admin/campus-locations/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal UserPrincipal principal, @PathVariable("id") UUID id) {
        service.delete(principal, id);
        return ResponseEntity.noContent().build();
    }
}
