package com.bahrdar_university.incident_reporting_system.business.service.impl;

import com.bahrdar_university.incident_reporting_system.business.dto.ResponderOpsDtos.*;
import com.bahrdar_university.incident_reporting_system.business.entity.CampusLocation;
import com.bahrdar_university.incident_reporting_system.business.entity.SafetyAnnouncement;
import com.bahrdar_university.incident_reporting_system.business.entity.User;
import com.bahrdar_university.incident_reporting_system.business.enums.Role;
import com.bahrdar_university.incident_reporting_system.business.exception.ApiException;
import com.bahrdar_university.incident_reporting_system.business.repository.CampusLocationRepository;
import com.bahrdar_university.incident_reporting_system.business.repository.SafetyAnnouncementRepository;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.IAuditLogService;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.ISafetyAnnouncementService;
import com.bahrdar_university.incident_reporting_system.security.AccessPolicy;
import com.bahrdar_university.incident_reporting_system.security.CurrentUser;
import com.bahrdar_university.incident_reporting_system.security.UserPrincipal;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@AllArgsConstructor
@Service
public class SafetyAnnouncementService implements ISafetyAnnouncementService {

    private final SafetyAnnouncementRepository announcements;
    private final CampusLocationRepository locations;
    private final CurrentUser currentUser;
    private final IAuditLogService auditLog;

    @Override
    @Transactional(readOnly = true)
    public List<AnnouncementDto> visibleFor(UserPrincipal principal) {
        Role viewerRole = principal != null ? currentUser.load(principal).getRole() : null;
        LocalDateTime now = LocalDateTime.now();
        return announcements.findActiveWithDetails().stream()
                .filter(a -> a.isCurrentlyVisible(now, viewerRole))
                .map(AnnouncementDto::from)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<AnnouncementDto> listAll() {
        return announcements.findAllWithDetails().stream()
                .map(AnnouncementDto::from)
                .toList();
    }

    @Override
    @Transactional
    public AnnouncementDto create(UserPrincipal principal, AnnouncementRequest req) {
        User admin = currentUser.load(principal);
        AccessPolicy.requireAdmin(admin, "Only administrators can publish safety announcements.");
        validateExpiry(req.expiresAt());

        SafetyAnnouncement ann = new SafetyAnnouncement();
        ann.setPublishedBy(admin);
        applyFields(ann, req);
        ann.setActive(req.active() == null || req.active());
        SafetyAnnouncement saved = announcements.save(ann);
        auditLog.record(admin, "ANNOUNCEMENT_PUBLISHED", "SAFETY_ANNOUNCEMENT",
                saved.getPublicId().toString(), "Published announcement: " + saved.getTitle());
        return AnnouncementDto.from(saved);
    }

    @Override
    @Transactional
    public AnnouncementDto update(UserPrincipal principal, UUID id, AnnouncementRequest req) {
        User admin = currentUser.load(principal);
        AccessPolicy.requireAdmin(admin, "Only administrators can update safety announcements.");

        SafetyAnnouncement ann = announcements.findByPublicId(id)
                .orElseThrow(() -> ApiException.notFound("Announcement not found."));
        if (req.expiresAt() != null && !req.expiresAt().equals(ann.getExpiresAt())) {
            validateExpiry(req.expiresAt());
        }
        applyFields(ann, req);
        if (req.active() != null) {
            ann.setActive(req.active());
        }
        SafetyAnnouncement saved = announcements.save(ann);
        auditLog.record(admin, "ANNOUNCEMENT_UPDATED", "SAFETY_ANNOUNCEMENT",
                saved.getPublicId().toString(), "Updated announcement: " + saved.getTitle());
        return AnnouncementDto.from(saved);
    }

    @Override
    @Transactional
    public void delete(UserPrincipal principal, UUID id) {
        User admin = currentUser.load(principal);
        AccessPolicy.requireAdmin(admin, "Only administrators can delete safety announcements.");
        SafetyAnnouncement ann = announcements.findByPublicId(id)
                .orElseThrow(() -> ApiException.notFound("Announcement not found."));
        announcements.delete(ann);
        auditLog.record(admin, "ANNOUNCEMENT_DELETED", "SAFETY_ANNOUNCEMENT",
                ann.getPublicId().toString(), "Deleted announcement: " + ann.getTitle());
    }

    private void applyFields(SafetyAnnouncement ann, AnnouncementRequest req) {
        ann.setTitle(req.title().trim());
        ann.setMessage(req.message().trim());
        ann.setSeverity(req.severity());
        ann.setTargetRole(req.targetRole());
        ann.setExpiresAt(req.expiresAt());
        if (req.campusLocationId() != null) {
            CampusLocation location = locations.findByPublicId(req.campusLocationId())
                    .filter(CampusLocation::isActive)
                    .orElseThrow(() -> ApiException.badRequest("Selected campus location is not available."));
            ann.setCampusLocation(location);
        } else {
            ann.setCampusLocation(null);
        }
    }

    private static void validateExpiry(LocalDateTime expiresAt) {
        if (expiresAt != null && !expiresAt.isAfter(LocalDateTime.now())) {
            throw ApiException.badRequest("Expiration time must be in the future.");
        }
    }
}
