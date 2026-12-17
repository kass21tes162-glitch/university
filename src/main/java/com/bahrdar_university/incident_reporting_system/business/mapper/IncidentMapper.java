package com.bahrdar_university.incident_reporting_system.business.mapper;

import com.bahrdar_university.incident_reporting_system.business.dto.IncidentDtos.Summary;
import com.bahrdar_university.incident_reporting_system.business.entity.Incident;
import com.bahrdar_university.incident_reporting_system.business.enums.Role;
import org.springframework.stereotype.Component;

/** Maps entities to DTOs. Must be called inside a transaction (lazy associations). */
@Component
public class IncidentMapper {

    public Summary toSummary(Incident i, Role viewerRole) {
        boolean reporterUser = viewerRole == Role.USER;
        boolean urgent = i.getPriority() == com.bahrdar_university.incident_reporting_system.business.enums.Priority.HIGH
                || i.getPriority() == com.bahrdar_university.incident_reporting_system.business.enums.Priority.CRITICAL;
        String reporterName = null;
        if (!reporterUser) {
            reporterName = (i.isAnonymous() || i.getReporter() == null) ? "Anonymous" : i.getReporter().getFullName();
        }
        return new Summary(
                i.getPublicId(),
                i.getReference(),
                i.getCategory().getName(),
                i.getLocation(),
                i.getLatitude(),
                i.getLongitude(),
                i.getIncidentDatetime(),
                reporterUser ? null : i.getPriority().name(),
                reporterUser ? null : i.getPriority().getLabel(),
                urgent,
                i.isAnonymous(),
                i.getStatus().name(),
                i.getStatus().getLabel(),
                reporterName,
                reporterUser || i.getAssignedOfficer() == null ? null : i.getAssignedOfficer().getFullName(),
                i.getCreatedAt(),
                i.getUpdatedAt(),
                reporterUser ? null : i.getExportedAt());
    }
}
