package com.bahrdar_university.incident_reporting_system.security;

import com.bahrdar_university.incident_reporting_system.business.entity.Incident;
import com.bahrdar_university.incident_reporting_system.business.entity.User;
import com.bahrdar_university.incident_reporting_system.business.enums.Role;
import com.bahrdar_university.incident_reporting_system.business.exception.ApiException;
import lombok.NoArgsConstructor;

@NoArgsConstructor
/**
 * Centralized role-based and object-level authorization checks for application services.
 */
public final class AccessPolicy {

    public static boolean isAdmin(User user) {
        return user.getRole() == Role.ADMIN;
    }

    public static boolean isStaff(User user) {
        return user.getRole() != Role.USER;
    }

    public static boolean isAssignedOfficer(User viewer, Incident incident) {
        return viewer.getRole() == Role.OFFICER
                && incident.getAssignedOfficer() != null
                && incident.getAssignedOfficer().getId().equals(viewer.getId());
    }

    public static void requireRole(User user, Role expected, String message) {
        if (user.getRole() != expected) {
            throw ApiException.forbidden(message);
        }
    }

    public static void requireAdmin(User user, String message) {
        requireRole(user, Role.ADMIN, message);
    }

    public static void requireStaff(User user, String message) {
        if (!isStaff(user)) {
            throw ApiException.forbidden(message);
        }
    }

    public static boolean canViewIncident(User viewer, Incident incident) {
        return switch (viewer.getRole()) {
            case ADMIN -> true;
            case USER -> !incident.isAnonymous()
                    && incident.getReporter() != null
                    && incident.getReporter().getId().equals(viewer.getId());
            case OFFICER -> isAssignedOfficer(viewer, incident);
        };
    }

    /** Object-level authorization. Hidden records answer 404 so their existence is not revealed. */
    public static Incident requireVisibleIncident(User viewer, Incident incident) {
        if (!canViewIncident(viewer, incident)) {
            throw ApiException.notFound("Incident not found.");
        }
        return incident;
    }
}
