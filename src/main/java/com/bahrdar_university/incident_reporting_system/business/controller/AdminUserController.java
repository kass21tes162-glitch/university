package com.bahrdar_university.incident_reporting_system.business.controller;

import com.bahrdar_university.incident_reporting_system.business.dto.PageResponse;
import com.bahrdar_university.incident_reporting_system.business.dto.UserDtos.*;
import com.bahrdar_university.incident_reporting_system.business.enums.AccountStatus;
import com.bahrdar_university.incident_reporting_system.business.enums.Role;
import com.bahrdar_university.incident_reporting_system.security.UserPrincipal;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.IUserService;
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
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminUserController {

    private final IUserService userService;

    @GetMapping("/users")
    public PageResponse<UserDto> list(@RequestParam(name = "q", required = false) String q,
                                      @RequestParam(name = "role", required = false) Role role,
                                      @RequestParam(name = "status", required = false) AccountStatus status,
                                      @RequestParam(name = "page", defaultValue = "0") int page,
                                      @RequestParam(name = "size", defaultValue = "10") int size) {
        return userService.search(q, role, status, page, size);
    }

    @GetMapping("/users/{id}")
    public UserDto get(@PathVariable("id") UUID id) {
        return userService.get(id);
    }

    @PostMapping("/users")
    public ResponseEntity<UserDto> create(@Valid @RequestBody CreateUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(userService.adminCreate(request));
    }

    @PutMapping("/users/{id}")
    public UserDto update(@AuthenticationPrincipal UserPrincipal principal,
                          @PathVariable("id") UUID id,
                          @Valid @RequestBody UpdateUserRequest request) {
        return userService.adminUpdate(principal, id, request);
    }

    @PatchMapping("/users/{id}/status")
    public UserDto setStatus(@AuthenticationPrincipal UserPrincipal principal,
                             @PathVariable("id") UUID id,
                             @Valid @RequestBody StatusRequest request) {
        return userService.setStatus(principal, id, request.status());
    }

    @PutMapping("/users/{id}/password")
    public ResponseEntity<Void> resetPassword(@PathVariable("id") UUID id,
                                              @Valid @RequestBody ResetPasswordRequest request) {
        userService.resetPassword(id, request.newPassword());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/users/{id}/password-reset-email")
    public AdminSendPasswordResetResponse sendPasswordResetEmail(@AuthenticationPrincipal UserPrincipal principal,
                                                                 @PathVariable("id") UUID id) {
        return userService.adminSendPasswordResetEmail(principal, id);
    }

    @GetMapping("/officers")
    public List<OfficerDto> officers() {
        return userService.activeOfficers();
    }
}
