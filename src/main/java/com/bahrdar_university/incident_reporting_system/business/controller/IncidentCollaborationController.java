package com.bahrdar_university.incident_reporting_system.business.controller;

import com.bahrdar_university.incident_reporting_system.business.dto.IncidentCollaborationDtos.*;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.IIncidentCollaborationService;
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
@RequestMapping("/api/incidents/{incidentId}")
public class IncidentCollaborationController {

    private final IIncidentCollaborationService service;

    // --- Comments ---

    @GetMapping("/comments")
    public List<CommentDto> listComments(@AuthenticationPrincipal UserPrincipal principal,
                                         @PathVariable("incidentId") UUID incidentId) {
        return service.listComments(principal, incidentId);
    }

    @PostMapping("/comments")
    public ResponseEntity<CommentDto> addComment(@AuthenticationPrincipal UserPrincipal principal,
                                                 @PathVariable("incidentId") UUID incidentId,
                                                 @Valid @RequestBody CommentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.addComment(principal, incidentId, request));
    }

    @PutMapping("/comments/{commentId}")
    public CommentDto editComment(@AuthenticationPrincipal UserPrincipal principal,
                                  @PathVariable("incidentId") UUID incidentId,
                                  @PathVariable("commentId") UUID commentId,
                                  @Valid @RequestBody CommentRequest request) {
        return service.editComment(principal, incidentId, commentId, request);
    }

    @DeleteMapping("/comments/{commentId}")
    public ResponseEntity<Void> deleteComment(@AuthenticationPrincipal UserPrincipal principal,
                                              @PathVariable("incidentId") UUID incidentId,
                                              @PathVariable("commentId") UUID commentId) {
        service.deleteComment(principal, incidentId, commentId);
        return ResponseEntity.noContent().build();
    }

    // --- Evidence Notes ---

    @GetMapping("/evidence")
    @PreAuthorize("hasAnyRole('OFFICER','ADMIN')")
    public List<EvidenceNoteDto> listEvidence(@AuthenticationPrincipal UserPrincipal principal,
                                              @PathVariable("incidentId") UUID incidentId) {
        return service.listEvidence(principal, incidentId);
    }

    @PostMapping("/evidence")
    @PreAuthorize("hasAnyRole('OFFICER','ADMIN')")
    public ResponseEntity<EvidenceNoteDto> addEvidence(@AuthenticationPrincipal UserPrincipal principal,
                                                       @PathVariable("incidentId") UUID incidentId,
                                                       @Valid @RequestBody EvidenceNoteRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.addEvidence(principal, incidentId, request));
    }

    @PostMapping("/evidence/{evidenceId}/verify")
    @PreAuthorize("hasRole('ADMIN')")
    public EvidenceNoteDto verifyEvidence(@AuthenticationPrincipal UserPrincipal principal,
                                          @PathVariable("incidentId") UUID incidentId,
                                          @PathVariable("evidenceId") UUID evidenceId) {
        return service.verifyEvidence(principal, incidentId, evidenceId);
    }

    // --- Escalations ---

    @GetMapping("/escalations")
    @PreAuthorize("hasAnyRole('OFFICER','ADMIN')")
    public List<EscalationDto> listEscalations(@AuthenticationPrincipal UserPrincipal principal,
                                               @PathVariable("incidentId") UUID incidentId) {
        return service.listEscalations(principal, incidentId);
    }

    @PostMapping("/escalations")
    @PreAuthorize("hasAnyRole('OFFICER','ADMIN')")
    public ResponseEntity<EscalationDto> escalate(@AuthenticationPrincipal UserPrincipal principal,
                                                  @PathVariable("incidentId") UUID incidentId,
                                                  @Valid @RequestBody EscalationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.escalate(principal, incidentId, request));
    }

    @PostMapping("/escalations/{escalationId}/acknowledge")
    @PreAuthorize("hasRole('ADMIN')")
    public EscalationDto acknowledgeEscalation(@AuthenticationPrincipal UserPrincipal principal,
                                               @PathVariable("incidentId") UUID incidentId,
                                               @PathVariable("escalationId") UUID escalationId) {
        return service.acknowledgeEscalation(principal, incidentId, escalationId);
    }

    // --- Feedback ---

    @GetMapping("/feedback")
    public FeedbackDto getFeedback(@AuthenticationPrincipal UserPrincipal principal,
                                   @PathVariable("incidentId") UUID incidentId) {
        return service.getFeedback(principal, incidentId);
    }

    @PostMapping("/feedback")
    @PreAuthorize("hasRole('USER')")
    public ResponseEntity<FeedbackDto> submitFeedback(@AuthenticationPrincipal UserPrincipal principal,
                                                      @PathVariable("incidentId") UUID incidentId,
                                                      @Valid @RequestBody FeedbackRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.submitFeedback(principal, incidentId, request));
    }

    // --- Witnesses ---

    @GetMapping("/witnesses")
    public List<WitnessDto> listWitnesses(@AuthenticationPrincipal UserPrincipal principal,
                                          @PathVariable("incidentId") UUID incidentId) {
        return service.listWitnesses(principal, incidentId);
    }

    @PostMapping("/witnesses")
    public ResponseEntity<WitnessDto> addWitness(@AuthenticationPrincipal UserPrincipal principal,
                                                 @PathVariable("incidentId") UUID incidentId,
                                                 @Valid @RequestBody WitnessRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.addWitness(principal, incidentId, request));
    }

    @PutMapping("/witnesses/{witnessId}")
    @PreAuthorize("hasAnyRole('OFFICER','ADMIN')")
    public WitnessDto updateWitness(@AuthenticationPrincipal UserPrincipal principal,
                                    @PathVariable("incidentId") UUID incidentId,
                                    @PathVariable("witnessId") UUID witnessId,
                                    @Valid @RequestBody WitnessRequest request) {
        return service.updateWitness(principal, incidentId, witnessId, request);
    }
}
