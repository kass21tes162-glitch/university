package com.bahrdar_university.incident_reporting_system.business.controller;

import com.bahrdar_university.incident_reporting_system.business.dto.IncidentDtos.*;
import com.bahrdar_university.incident_reporting_system.business.dto.PageResponse;
import com.bahrdar_university.incident_reporting_system.security.UserPrincipal;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.IIncidentService;
import com.bahrdar_university.incident_reporting_system.business.model.ImageContent;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
@AllArgsConstructor
@RestController
public class IncidentController {

    private final IIncidentService service;
    @PostMapping(value = "/api/incidents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<Detail> create(@AuthenticationPrincipal UserPrincipal principal,
                                         @Valid @ModelAttribute CreateRequest request,
                                         @RequestParam(value = "images", required = false) List<MultipartFile> images) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(principal, request, images));
    }

    @PostMapping(value = "/api/incidents/anonymous", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<AnonymousReportResponse> createAnonymous(
            @Valid @ModelAttribute CreateRequest request,
            @RequestParam(value = "images", required = false) List<MultipartFile> images) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.createAnonymous(request, images));
    }

    @GetMapping("/api/incidents")
    public PageResponse<Summary> list(@AuthenticationPrincipal UserPrincipal principal,
                                      Filter filter,
                                      @RequestParam(name = "page", defaultValue = "0") int page,
                                      @RequestParam(name = "size", defaultValue = "10") int size) {
        return service.search(principal, filter, page, size);
    }

    @GetMapping("/api/incidents/{id}")
    public Detail get(@AuthenticationPrincipal UserPrincipal principal, @PathVariable("id") UUID id) {
        return service.get(principal, id);
    }

    @GetMapping("/api/incidents/{id}/images/{imageId}")
    public ResponseEntity<org.springframework.core.io.Resource> image(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable("id") UUID id,
            @PathVariable("imageId") UUID imageId) {
        ImageContent content = service.loadImage(principal, id, imageId);
        ContentDisposition disposition = ContentDisposition.inline()
                .filename(content.fileName(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.contentType()))
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .cacheControl(CacheControl.noStore())
                .body(content.resource());
    }

    @PostMapping("/api/incidents/{id}/status")
    public Detail changeStatus(@AuthenticationPrincipal UserPrincipal principal,
                               @PathVariable("id") UUID id,
                               @Valid @RequestBody StatusChangeRequest request) {
        return service.changeStatus(principal, id, request);
    }

    @PostMapping("/api/incidents/{id}/reopen")
    @PreAuthorize("hasRole('ADMIN')")
    public Detail reopen(@AuthenticationPrincipal UserPrincipal principal,
                         @PathVariable("id") UUID id,
                         @Valid @RequestBody ReopenRequest request) {
        return service.reopen(principal, id, request);
    }

    @PostMapping("/api/incidents/{id}/assign")
    @PreAuthorize("hasRole('ADMIN')")
    public Detail assign(@AuthenticationPrincipal UserPrincipal principal,
                         @PathVariable("id") UUID id,
                         @Valid @RequestBody AssignRequest request) {
        return service.assign(principal, id, request);
    }

    @PutMapping("/api/incidents/{id}/priority")
    @PreAuthorize("hasRole('ADMIN')")
    public Detail priority(@AuthenticationPrincipal UserPrincipal principal,
                           @PathVariable("id") UUID id,
                           @Valid @RequestBody PriorityRequest request) {
        return service.setPriority(principal, id, request.priority());
    }

    @PutMapping("/api/incidents/{id}/category")
    @PreAuthorize("hasRole('ADMIN')")
    public Detail category(@AuthenticationPrincipal UserPrincipal principal,
                           @PathVariable("id") UUID id,
                           @Valid @RequestBody CategoryChangeRequest request) {
        return service.setCategory(principal, id, request.categoryId());
    }

    @PostMapping("/api/incidents/{id}/updates")
    @PreAuthorize("hasAnyRole('OFFICER','ADMIN')")
    public Detail addNote(@AuthenticationPrincipal UserPrincipal principal,
                          @PathVariable("id") UUID id,
                          @Valid @RequestBody NoteRequest request) {
        return service.addNote(principal, id, request);
    }

    @GetMapping("/api/admin/incidents/export")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<byte[]> export(@AuthenticationPrincipal UserPrincipal principal, Filter filter) {
        String csv = service.exportCsv(principal, filter);
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"incidents-" + LocalDate.now() + ".csv\"")
                .cacheControl(CacheControl.noStore())
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }

    @DeleteMapping("/api/admin/incidents/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal UserPrincipal principal, @PathVariable("id") UUID id) {
        service.delete(principal, id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/api/admin/incidents/exported")
    @PreAuthorize("hasRole('ADMIN')")
    public Map<String, Integer> deleteExported(@AuthenticationPrincipal UserPrincipal principal, Filter filter) {
        return Map.of("deleted", service.deleteExported(principal, filter));
    }
}
