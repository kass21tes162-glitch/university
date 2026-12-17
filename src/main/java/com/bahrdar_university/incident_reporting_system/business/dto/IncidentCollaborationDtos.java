package com.bahrdar_university.incident_reporting_system.business.dto;

import com.bahrdar_university.incident_reporting_system.business.entity.*;
import com.bahrdar_university.incident_reporting_system.business.enums.EvidenceType;
import com.bahrdar_university.incident_reporting_system.business.enums.Priority;
import com.bahrdar_university.incident_reporting_system.business.validation.ValidPhone;
import jakarta.validation.constraints.*;

import java.time.LocalDateTime;
import java.util.UUID;

public final class IncidentCollaborationDtos {

    private IncidentCollaborationDtos() {
    }

    // --- Evidence Notes ---
    public record EvidenceNoteRequest(
            @NotBlank(message = "Title is required") @Size(min = 2, max = 150) String title,
            @NotNull(message = "Evidence type is required") EvidenceType evidenceType,
            @NotBlank(message = "Note is required") @Size(min = 3, max = 2000) String note,
            @Size(max = 255) String storageReference) {
    }

    public record EvidenceNoteDto(
            UUID id,
            String title,
            String evidenceType,
            String evidenceTypeLabel,
            String note,
            String storageReference,
            String recordedByName,
            boolean verified,
            String verifiedByName,
            LocalDateTime verifiedAt,
            LocalDateTime createdAt) {

        public static EvidenceNoteDto from(EvidenceNote e) {
            return new EvidenceNoteDto(
                    e.getPublicId(),
                    e.getTitle(),
                    e.getEvidenceType().name(),
                    e.getEvidenceType().getLabel(),
                    e.getNote(),
                    e.getStorageReference(),
                    e.getRecordedBy().getFullName(),
                    e.isVerified(),
                    e.getVerifiedBy() != null ? e.getVerifiedBy().getFullName() : null,
                    e.getVerifiedAt(),
                    e.getCreatedAt());
        }
    }

    // --- Incident Comments ---
    public record CommentRequest(
            @NotBlank(message = "Comment cannot be empty") @Size(max = 2000) String body,
            Boolean internalOnly) {
    }

    public record CommentDto(
            UUID id,
            String body,
            boolean internalOnly,
            boolean edited,
            String authorName,
            String authorRole,
            boolean mine,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {
    }

    // --- Incident Escalations ---
    public record EscalationRequest(
            @NotNull(message = "Target priority is required") Priority newPriority,
            @NotBlank(message = "Escalation reason is required") @Size(min = 5, max = 1000) String reason,
            UUID escalatedToId) {
    }

    public record EscalationDto(
            UUID id,
            String previousPriority,
            String newPriority,
            String reason,
            String escalatedByName,
            String escalatedToName,
            boolean acknowledged,
            String acknowledgedByName,
            LocalDateTime acknowledgedAt,
            LocalDateTime createdAt) {

        public static EscalationDto from(IncidentEscalation e) {
            return new EscalationDto(
                    e.getPublicId(),
                    e.getPreviousPriority().name(),
                    e.getNewPriority().name(),
                    e.getReason(),
                    e.getEscalatedBy().getFullName(),
                    e.getEscalatedTo() != null ? e.getEscalatedTo().getFullName() : null,
                    e.isAcknowledged(),
                    e.getAcknowledgedBy() != null ? e.getAcknowledgedBy().getFullName() : null,
                    e.getAcknowledgedAt(),
                    e.getCreatedAt());
        }
    }

    // --- Incident Feedback ---
    public record FeedbackRequest(
            @NotNull(message = "Rating is required") @Min(1) @Max(5) Integer rating,
            @Min(1) @Max(5) Integer responseSpeedRating,
            @Size(max = 1000) String comment) {
    }

    public record FeedbackDto(
            UUID id,
            int rating,
            Integer responseSpeedRating,
            String comment,
            String submittedByName,
            LocalDateTime createdAt,
            LocalDateTime updatedAt) {

        public static FeedbackDto from(IncidentFeedback f) {
            return new FeedbackDto(
                    f.getPublicId(),
                    f.getRating(),
                    f.getResponseSpeedRating(),
                    f.getComment(),
                    f.getSubmittedBy().getFullName(),
                    f.getCreatedAt(),
                    f.getUpdatedAt());
        }
    }

    // --- Incident Witnesses ---
    public record WitnessRequest(
            @NotBlank(message = "Witness full name is required") @Size(min = 2, max = 120) String fullName,
            @ValidPhone String phone,
            @Email(message = "Enter a valid email address") @Size(max = 150) String email,
            @Size(max = 80) String affiliation,
            @Size(max = 2000) String statement,
            Boolean contacted) {
    }

    public record WitnessDto(
            UUID id,
            String fullName,
            String phone,
            String email,
            String affiliation,
            String statement,
            boolean contacted,
            String addedByName,
            LocalDateTime createdAt) {

        public static WitnessDto from(IncidentWitness w) {
            return new WitnessDto(
                    w.getPublicId(),
                    w.getFullName(),
                    w.getPhone(),
                    w.getEmail(),
                    w.getAffiliation(),
                    w.getStatement(),
                    w.isContacted(),
                    w.getAddedBy().getFullName(),
                    w.getCreatedAt());
        }
    }
}
