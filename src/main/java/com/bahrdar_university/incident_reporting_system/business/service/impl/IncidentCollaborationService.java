package com.bahrdar_university.incident_reporting_system.business.service.impl;

import com.bahrdar_university.incident_reporting_system.business.dto.IncidentCollaborationDtos.*;
import com.bahrdar_university.incident_reporting_system.business.entity.*;
import com.bahrdar_university.incident_reporting_system.business.enums.IncidentStatus;
import com.bahrdar_university.incident_reporting_system.business.enums.Role;
import com.bahrdar_university.incident_reporting_system.business.enums.UpdateType;
import com.bahrdar_university.incident_reporting_system.business.exception.ApiException;
import com.bahrdar_university.incident_reporting_system.business.validation.PhoneValidator;
import com.bahrdar_university.incident_reporting_system.business.repository.*;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.IAuditLogService;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.IIncidentCollaborationService;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.INotificationService;
import com.bahrdar_university.incident_reporting_system.security.AccessPolicy;
import com.bahrdar_university.incident_reporting_system.security.CurrentUser;
import com.bahrdar_university.incident_reporting_system.security.UserPrincipal;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@AllArgsConstructor
@Service
public class IncidentCollaborationService implements IIncidentCollaborationService {

    private final IncidentRepository incidents;
    private final UserRepository users;
    private final IncidentCommentRepository comments;
    private final EvidenceNoteRepository evidenceNotes;
    private final IncidentEscalationRepository escalations;
    private final IncidentFeedbackRepository feedbacks;
    private final IncidentWitnessRepository witnesses;
    private final IncidentUpdateRepository updates;
    private final INotificationService notifications;
    private final IAuditLogService auditLog;
    private final CurrentUser currentUser;

    // ------------------------------------------------------------------ comments

    @Override
    @Transactional(readOnly = true)
    public List<CommentDto> listComments(UserPrincipal principal, UUID incidentId) {
        User viewer = currentUser.load(principal);
        Incident incident = loadVisible(viewer, incidentId);
        boolean includeInternal = AccessPolicy.isStaff(viewer);
        return comments.findVisibleComments(incident.getId(), includeInternal).stream()
                .map(c -> toCommentDto(c, viewer))
                .toList();
    }

    @Override
    @Transactional
    public CommentDto addComment(UserPrincipal principal, UUID incidentId, CommentRequest req) {
        User actor = currentUser.load(principal);
        Incident incident = loadVisible(actor, incidentId);
        if (incident.getStatus() == IncidentStatus.CLOSED) {
            throw ApiException.conflict("Comments cannot be added to a closed incident.");
        }
        boolean internalOnly = Boolean.TRUE.equals(req.internalOnly());
        if (internalOnly && !AccessPolicy.isStaff(actor)) {
            throw ApiException.forbidden("Users cannot post internal-only comments.");
        }

        IncidentComment comment = new IncidentComment();
        comment.setIncident(incident);
        comment.setAuthor(actor);
        comment.setBody(req.body().trim());
        comment.setInternalOnly(internalOnly);
        IncidentComment saved = comments.save(comment);

        notifyCommentParticipants(incident, actor, internalOnly);
        auditLog.record(actor, "INCIDENT_COMMENT_ADDED", "INCIDENT",
                incident.getPublicId().toString(),
                (internalOnly ? "Internal comment" : "Public comment") + " added on " + incident.getReference());
        return toCommentDto(saved, actor);
    }

    @Override
    @Transactional
    public CommentDto editComment(UserPrincipal principal, UUID incidentId, UUID commentId, CommentRequest req) {
        User actor = currentUser.load(principal);
        Incident incident = loadVisible(actor, incidentId);
        IncidentComment comment = comments.findByPublicIdAndIncidentId(commentId, incident.getId())
                .orElseThrow(() -> ApiException.notFound("Comment not found."));
        if (!comment.getAuthor().getId().equals(actor.getId()) && !AccessPolicy.isAdmin(actor)) {
            throw ApiException.forbidden("You can only edit your own comments.");
        }
        comment.editBody(req.body());
        return toCommentDto(comments.save(comment), actor);
    }

    @Override
    @Transactional
    public void deleteComment(UserPrincipal principal, UUID incidentId, UUID commentId) {
        User actor = currentUser.load(principal);
        Incident incident = loadVisible(actor, incidentId);
        IncidentComment comment = comments.findByPublicIdAndIncidentId(commentId, incident.getId())
                .orElseThrow(() -> ApiException.notFound("Comment not found."));
        if (!comment.getAuthor().getId().equals(actor.getId()) && !AccessPolicy.isAdmin(actor)) {
            throw ApiException.forbidden("You can only delete your own comments.");
        }
        comments.delete(comment);
        auditLog.record(actor, "INCIDENT_COMMENT_DELETED", "INCIDENT",
                incident.getPublicId().toString(), "Deleted comment " + commentId);
    }

    // ------------------------------------------------------------------ evidence notes

    @Override
    @Transactional(readOnly = true)
    public List<EvidenceNoteDto> listEvidence(UserPrincipal principal, UUID incidentId) {
        User viewer = currentUser.load(principal);
        AccessPolicy.requireStaff(viewer, "Only staff can view chain-of-custody evidence notes.");
        Incident incident = loadVisible(viewer, incidentId);
        return evidenceNotes.findByIncidentIdWithUsers(incident.getId()).stream()
                .map(EvidenceNoteDto::from)
                .toList();
    }

    @Override
    @Transactional
    public EvidenceNoteDto addEvidence(UserPrincipal principal, UUID incidentId, EvidenceNoteRequest req) {
        User actor = currentUser.load(principal);
        AccessPolicy.requireStaff(actor, "Only staff can record evidence notes.");
        Incident incident = loadVisible(actor, incidentId);
        if (incident.getStatus() == IncidentStatus.CLOSED) {
            throw ApiException.conflict("Evidence cannot be added to a closed incident.");
        }

        EvidenceNote note = new EvidenceNote();
        note.setIncident(incident);
        note.setRecordedBy(actor);
        note.setTitle(req.title().trim());
        note.setEvidenceType(req.evidenceType());
        note.setNote(req.note().trim());
        note.setStorageReference(clean(req.storageReference()));
        EvidenceNote saved = evidenceNotes.save(note);

        auditLog.record(actor, "EVIDENCE_RECORDED", "INCIDENT",
                incident.getPublicId().toString(),
                "Recorded " + saved.getEvidenceType().name() + " evidence: " + saved.getTitle());
        return EvidenceNoteDto.from(saved);
    }

    @Override
    @Transactional
    public EvidenceNoteDto verifyEvidence(UserPrincipal principal, UUID incidentId, UUID evidenceId) {
        User admin = currentUser.load(principal);
        AccessPolicy.requireAdmin(admin, "Only administrators can verify evidence.");
        Incident incident = loadVisible(admin, incidentId);
        EvidenceNote note = evidenceNotes.findByPublicIdAndIncidentId(evidenceId, incident.getId())
                .orElseThrow(() -> ApiException.notFound("Evidence note not found."));
        if (note.isVerified()) {
            throw ApiException.conflict("This evidence note is already verified.");
        }
        note.markVerified(admin);
        EvidenceNote saved = evidenceNotes.save(note);
        auditLog.record(admin, "EVIDENCE_VERIFIED", "INCIDENT",
                incident.getPublicId().toString(), "Verified evidence " + saved.getTitle());
        return EvidenceNoteDto.from(saved);
    }

    // ------------------------------------------------------------------ escalations

    @Override
    @Transactional(readOnly = true)
    public List<EscalationDto> listEscalations(UserPrincipal principal, UUID incidentId) {
        User viewer = currentUser.load(principal);
        AccessPolicy.requireStaff(viewer, "Only staff can view incident escalations.");
        Incident incident = loadVisible(viewer, incidentId);
        return escalations.findByIncidentIdWithUsers(incident.getId()).stream()
                .map(EscalationDto::from)
                .toList();
    }

    @Override
    @Transactional
    public EscalationDto escalate(UserPrincipal principal, UUID incidentId, EscalationRequest req) {
        User actor = currentUser.load(principal);
        AccessPolicy.requireStaff(actor, "Only staff can escalate incidents.");
        Incident incident = loadVisible(actor, incidentId);
        if (incident.getStatus() == IncidentStatus.RESOLVED || incident.getStatus() == IncidentStatus.CLOSED) {
            throw ApiException.conflict("Resolved or closed incidents cannot be escalated.");
        }
        if (req.newPriority().ordinal() < incident.getPriority().ordinal()) {
            throw ApiException.badRequest("Escalation target priority cannot be lower than current priority.");
        }

        User targetAdmin = null;
        if (req.escalatedToId() != null) {
            targetAdmin = users.findByPublicId(req.escalatedToId())
                    .filter(u -> u.getRole() == Role.ADMIN && u.isActive())
                    .orElseThrow(() -> ApiException.badRequest("Selected escalation target administrator is not available."));
        }

        var previous = incident.getPriority();
        incident.setPriority(req.newPriority());
        incidents.save(incident);

        IncidentEscalation esc = new IncidentEscalation();
        esc.setIncident(incident);
        esc.setEscalatedBy(actor);
        esc.setEscalatedTo(targetAdmin);
        esc.setPreviousPriority(previous);
        esc.setNewPriority(req.newPriority());
        esc.setReason(req.reason().trim());
        IncidentEscalation saved = escalations.save(esc);

        updates.save(new IncidentUpdate(
                incident,
                actor,
                UpdateType.PRIORITY_CHANGE,
                incident.getStatus(),
                "Incident escalated (" + previous.getLabel() + " -> " + req.newPriority().getLabel() + "): " + saved.getReason(),
                false));

        String alertMsg = "[URGENT] " + incident.getReference() + " was escalated to " + req.newPriority().getLabel() + ".";
        if (targetAdmin != null) {
            notifications.notifyUser(targetAdmin, incident, alertMsg);
        } else {
            notifications.notifyAdmins(incident, actor.getId(), alertMsg);
        }
        if (req.newPriority() == com.bahrdar_university.incident_reporting_system.business.enums.Priority.HIGH
                || req.newPriority() == com.bahrdar_university.incident_reporting_system.business.enums.Priority.CRITICAL) {
            if (incident.getAssignedOfficer() != null && !incident.getAssignedOfficer().getId().equals(actor.getId())) {
                notifications.notifyUser(incident.getAssignedOfficer(), incident, alertMsg);
            }
            if (incident.getReporter() != null && !incident.getReporter().getId().equals(actor.getId())) {
                notifications.notifyUser(incident.getReporter(), incident,
                        "[URGENT] Your report " + incident.getReference() + " at " + incident.getLocation()
                                + " was marked as " + req.newPriority().getLabel() + " priority for immediate attention.");
            }
            if (targetAdmin != null) {
                notifications.notifyUserSms(targetAdmin, incident,
                        "Escalated to " + req.newPriority().getLabel() + ": " + saved.getReason());
            }
            notifications.notifyUrgentIncidentSms(incident, actor.getId(), true,
                    incident.getReference() + " escalated to " + req.newPriority().getLabel()
                            + " at " + incident.getLocation() + ". Reason: " + saved.getReason());
        }
        auditLog.record(actor, "INCIDENT_ESCALATED", "INCIDENT",
                incident.getPublicId().toString(),
                "Escalated from " + previous.name() + " to " + req.newPriority().name());
        return EscalationDto.from(saved);
    }

    @Override
    @Transactional
    public EscalationDto acknowledgeEscalation(UserPrincipal principal, UUID incidentId, UUID escalationId) {
        User admin = currentUser.load(principal);
        AccessPolicy.requireAdmin(admin, "Only administrators can acknowledge escalations.");
        Incident incident = loadVisible(admin, incidentId);
        IncidentEscalation esc = escalations.findByPublicIdAndIncidentId(escalationId, incident.getId())
                .orElseThrow(() -> ApiException.notFound("Escalation record not found."));
        if (esc.isAcknowledged()) {
            throw ApiException.conflict("This escalation has already been acknowledged.");
        }
        esc.acknowledge(admin);
        IncidentEscalation saved = escalations.save(esc);
        notifications.notifyUser(esc.getEscalatedBy(), incident,
                "Your escalation on " + incident.getReference() + " was acknowledged.");
        auditLog.record(admin, "ESCALATION_ACKNOWLEDGED", "INCIDENT",
                incident.getPublicId().toString(), "Acknowledged escalation " + escalationId);
        return EscalationDto.from(saved);
    }

    // ------------------------------------------------------------------ feedback

    @Override
    @Transactional(readOnly = true)
    public FeedbackDto getFeedback(UserPrincipal principal, UUID incidentId) {
        User viewer = currentUser.load(principal);
        Incident incident = loadVisible(viewer, incidentId);
        IncidentFeedback feedback = feedbacks.findByIncidentIdWithUser(incident.getId())
                .orElseThrow(() -> ApiException.notFound("Feedback has not been submitted for this incident."));
        return FeedbackDto.from(feedback);
    }

    @Override
    @Transactional
    public FeedbackDto submitFeedback(UserPrincipal principal, UUID incidentId, FeedbackRequest req) {
        User reporter = currentUser.load(principal);
        AccessPolicy.requireRole(reporter, Role.USER, "Only the reporting user can submit feedback.");
        Incident incident = loadVisible(reporter, incidentId);
        if (!IncidentFeedback.canSubmitFor(incident)) {
            throw ApiException.conflict("Feedback can only be submitted once the incident is resolved or closed.");
        }
        if (feedbacks.existsByIncidentId(incident.getId())) {
            throw ApiException.conflict("Feedback has already been submitted for this incident.");
        }

        IncidentFeedback feedback = new IncidentFeedback();
        feedback.setIncident(incident);
        feedback.setSubmittedBy(reporter);
        feedback.setRating(req.rating());
        feedback.setResponseSpeedRating(req.responseSpeedRating());
        feedback.setComment(clean(req.comment()));
        IncidentFeedback saved = feedbacks.save(feedback);

        notifications.notifyAdmins(incident, reporter.getId(),
                "Feedback (" + saved.getRating() + "/5) received for " + incident.getReference() + ".");
        auditLog.record(reporter, "INCIDENT_FEEDBACK_SUBMITTED", "INCIDENT",
                incident.getPublicId().toString(), "Rating=" + saved.getRating());
        return FeedbackDto.from(saved);
    }

    // ------------------------------------------------------------------ witnesses

    @Override
    @Transactional(readOnly = true)
    public List<WitnessDto> listWitnesses(UserPrincipal principal, UUID incidentId) {
        User viewer = currentUser.load(principal);
        Incident incident = loadVisible(viewer, incidentId);
        return witnesses.findByIncidentIdWithUser(incident.getId()).stream()
                .map(WitnessDto::from)
                .toList();
    }

    @Override
    @Transactional
    public WitnessDto addWitness(UserPrincipal principal, UUID incidentId, WitnessRequest req) {
        User actor = currentUser.load(principal);
        Incident incident = loadVisible(actor, incidentId);
        if (incident.getStatus() == IncidentStatus.CLOSED) {
            throw ApiException.conflict("Witnesses cannot be added to a closed incident.");
        }

        IncidentWitness w = new IncidentWitness();
        w.setIncident(incident);
        w.setAddedBy(actor);
        applyWitnessFields(w, req, AccessPolicy.isStaff(actor));
        IncidentWitness saved = witnesses.save(w);
        auditLog.record(actor, "WITNESS_ADDED", "INCIDENT",
                incident.getPublicId().toString(), "Added witness " + saved.getFullName());
        return WitnessDto.from(saved);
    }

    @Override
    @Transactional
    public WitnessDto updateWitness(UserPrincipal principal, UUID incidentId, UUID witnessId, WitnessRequest req) {
        User actor = currentUser.load(principal);
        AccessPolicy.requireStaff(actor, "Only staff can update witness records.");
        Incident incident = loadVisible(actor, incidentId);
        IncidentWitness w = witnesses.findByPublicIdAndIncidentId(witnessId, incident.getId())
                .orElseThrow(() -> ApiException.notFound("Witness record not found."));
        applyWitnessFields(w, req, true);
        IncidentWitness saved = witnesses.save(w);
        auditLog.record(actor, "WITNESS_UPDATED", "INCIDENT",
                incident.getPublicId().toString(), "Updated witness " + saved.getFullName());
        return WitnessDto.from(saved);
    }

    // ------------------------------------------------------------------ helpers

    private Incident loadVisible(User viewer, UUID publicId) {
        Incident incident = incidents.findWithDetailsByPublicId(publicId)
                .orElseThrow(() -> ApiException.notFound("Incident not found."));
        return AccessPolicy.requireVisibleIncident(viewer, incident);
    }

    private void notifyCommentParticipants(Incident incident, User actor, boolean internalOnly) {
        String msg = "New comment on " + incident.getReference() + ".";
        if (!internalOnly && !incident.isAnonymous() && incident.getReporter() != null
                && !incident.getReporter().getId().equals(actor.getId())) {
            notifications.notifyUser(incident.getReporter(), incident, msg);
        }
        if (incident.getAssignedOfficer() != null && !incident.getAssignedOfficer().getId().equals(actor.getId())) {
            notifications.notifyUser(incident.getAssignedOfficer(), incident, msg);
        }
        if (actor.getRole() != Role.ADMIN) {
            notifications.notifyAdmins(incident, actor.getId(), msg);
        }
    }

    private static CommentDto toCommentDto(IncidentComment c, User viewer) {
        boolean reporterViewer = viewer.getRole() == Role.USER;
        boolean mine = c.getAuthor().getId().equals(viewer.getId());
        String authorName = (reporterViewer && !mine) ? "BiT Security Team" : c.getAuthor().getFullName();
        String authorRole = (reporterViewer && !mine) ? "" : c.getAuthor().getRole().getLabel();
        return new CommentDto(
                c.getPublicId(),
                c.getBody(),
                c.isInternalOnly(),
                c.isEdited(),
                authorName,
                authorRole,
                mine,
                c.getCreatedAt(),
                c.getUpdatedAt());
    }

    private static void applyWitnessFields(IncidentWitness w, WitnessRequest req, boolean staff) {
        String phone = clean(req.phone());
        PhoneValidator.validateOrThrow(phone);
        w.setFullName(req.fullName().trim());
        w.setPhone(phone);
        w.setEmail(clean(req.email()));
        w.setAffiliation(clean(req.affiliation()));
        w.setStatement(clean(req.statement()));
        if (staff && req.contacted() != null) {
            w.setContacted(req.contacted());
        }
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
