package com.bahrdar_university.incident_reporting_system.business.dto;

import com.bahrdar_university.incident_reporting_system.business.enums.IncidentStatus;
import com.bahrdar_university.incident_reporting_system.business.enums.Priority;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public final class IncidentDtos {

    private IncidentDtos() {
    }
    public record CreateRequest(
            @NotNull(message = "Category is required") Long categoryId,
            @NotBlank(message = "Location is required") @Size(min = 3, max = 200, message = "Location must be 3-200 characters") String location,
            @NotNull(message = "Date and time of the incident is required")
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime incidentDatetime,
            @NotBlank(message = "Description is required") @Size(min = 10, max = 5000, message = "Description must be 10-5000 characters") String description,
            @DecimalMin(value = "-90.0", message = "Latitude must be between -90 and 90")
            @DecimalMax(value = "90.0", message = "Latitude must be between -90 and 90") Double latitude,
            @DecimalMin(value = "-180.0", message = "Longitude must be between -180 and 180")
            @DecimalMax(value = "180.0", message = "Longitude must be between -180 and 180") Double longitude,
            Boolean urgent,
            Boolean anonymous) {

        public CreateRequest(Long categoryId, String location, LocalDateTime incidentDatetime,
                             String description, Double latitude, Double longitude) {
            this(categoryId, location, incidentDatetime, description, latitude, longitude, Boolean.FALSE, Boolean.FALSE);
        }

        public CreateRequest(Long categoryId, String location, LocalDateTime incidentDatetime,
                             String description, Double latitude, Double longitude, Boolean urgent) {
            this(categoryId, location, incidentDatetime, description, latitude, longitude, urgent, Boolean.FALSE);
        }
    }

    public record StatusChangeRequest(
            @NotNull(message = "Status is required") IncidentStatus status,
            @Size(max = 2000, message = "Note must be at most 2000 characters") String note,
            Boolean visibleToReporter) {
    }

    public record ReopenRequest(
            @NotBlank(message = "Reason is required to reopen a closed report")
            @Size(max = 2000, message = "Reason must be at most 2000 characters") String reason,
            Boolean visibleToReporter) {
    }

    public record AssignRequest(
            @NotNull(message = "Select a security officer") UUID officerId,
            @Size(max = 500, message = "Note must be at most 500 characters") String note) {
    }

    public record PriorityRequest(@NotNull(message = "Priority is required") Priority priority) {
    }

    public record CategoryChangeRequest(@NotNull(message = "Category is required") Long categoryId) {
    }

    public record NoteRequest(
            @NotBlank(message = "Note is required") @Size(max = 2000, message = "Note must be at most 2000 characters") String note,
            Boolean visibleToReporter) {
    }
    public record Filter(IncidentStatus status, Priority priority, Long categoryId, String q,
                         @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                         @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                         UUID officerId, Boolean unassigned, String sort) {
    }

    public record CategoryRef(Long id, String name) {
    }

    public record Person(UUID id, String fullName, String email, String phone) {
    }

    public record Summary(UUID id, String reference, String categoryName, String location,
                          Double latitude, Double longitude,
                          LocalDateTime incidentDatetime, String priority, String priorityLabel,
                          boolean urgent, boolean anonymous,
                          String status, String statusLabel, String reporterName, String assignedOfficerName,
                          LocalDateTime createdAt, LocalDateTime updatedAt, LocalDateTime exportedAt) {
    }

    public record ImageDto(UUID id, String originalFileName, String contentType, long sizeBytes, String url) {
    }

    public record UpdateDto(Long id, String updateType, String status, String statusLabel, String note,
                            boolean visibleToReporter, String authorName, String authorRole,
                            LocalDateTime createdAt) {
    }

    public record AssignmentDto(Long id, String officerName, String assignedByName, String note,
                                LocalDateTime assignedAt) {
    }

    public record StatusOption(String status, String label) {
    }

    public record Actions(List<StatusOption> statusTransitions, boolean canAssign, boolean canAddNote,
                          boolean canChangePriority, boolean canChangeCategory, boolean canDelete) {
    }

    public record Detail(UUID id, String reference, CategoryRef category, String location,
                         Double latitude, Double longitude,
                         LocalDateTime incidentDatetime, String description, String priority, String priorityLabel,
                         boolean urgent, boolean anonymous,
                         String status, String statusLabel, LocalDateTime createdAt, LocalDateTime updatedAt,
                         LocalDateTime closedAt, LocalDateTime exportedAt, Person reporter, Person assignedOfficer,
                         boolean assigned, List<ImageDto> images, List<UpdateDto> updates,
                         List<AssignmentDto> assignments, Actions actions) {
    }

    public record AnonymousReportResponse(UUID id, String reference, String categoryName, String location,
                                          LocalDateTime incidentDatetime, String status, String statusLabel,
                                          boolean urgent, boolean anonymous, LocalDateTime createdAt) {
    }
}
