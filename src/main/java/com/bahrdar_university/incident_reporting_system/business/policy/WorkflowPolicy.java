package com.bahrdar_university.incident_reporting_system.business.policy;

import com.bahrdar_university.incident_reporting_system.business.enums.IncidentStatus;
import com.bahrdar_university.incident_reporting_system.business.enums.Role;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import static com.bahrdar_university.incident_reporting_system.business.enums.IncidentStatus.*;

public final class WorkflowPolicy {

    private static final Map<Role, Map<IncidentStatus, Set<IncidentStatus>>> RULES = new EnumMap<>(Role.class);

    static {
        Map<IncidentStatus, Set<IncidentStatus>> admin = new EnumMap<>(IncidentStatus.class);
        admin.put(SUBMITTED, EnumSet.of(UNDER_REVIEW));
        admin.put(RESOLVED, EnumSet.of(CLOSED, IN_PROGRESS));
        admin.put(CLOSED, EnumSet.of(UNDER_REVIEW));
        RULES.put(Role.ADMIN, admin);

        Map<IncidentStatus, Set<IncidentStatus>> officer = new EnumMap<>(IncidentStatus.class);
        officer.put(ASSIGNED, EnumSet.of(IN_PROGRESS));
        officer.put(IN_PROGRESS, EnumSet.of(RESOLVED));
        RULES.put(Role.OFFICER, officer);

        RULES.put(Role.USER, new EnumMap<>(IncidentStatus.class));
    }

    private WorkflowPolicy() {
    }

    public static Set<IncidentStatus> allowedTargets(Role role, IncidentStatus from) {
        return RULES.getOrDefault(role, Map.of()).getOrDefault(from, EnumSet.noneOf(IncidentStatus.class));
    }

    public static boolean canTransition(Role role, IncidentStatus from, IncidentStatus to) {
        return allowedTargets(role, from).contains(to);
    }

    /** Assigning (or reassigning) is only possible after review has started and before resolution. */
    public static boolean canAssign(IncidentStatus status) {
        return status == UNDER_REVIEW || status == ASSIGNED || status == IN_PROGRESS;
    }

    public static boolean canAddNote(Role role, IncidentStatus status) {
        return switch (role) {
            case ADMIN -> status != CLOSED;
            case OFFICER -> status == ASSIGNED || status == IN_PROGRESS;
            case USER -> false;
        };
    }

    public static boolean canEditTriage(IncidentStatus status) {
        return status != CLOSED;
    }

    /** A summary note is mandatory when work is declared finished, sent back for rework, or reopened. */
    public static boolean noteRequired(IncidentStatus from, IncidentStatus to) {
        return from == CLOSED || to == RESOLVED || (from == RESOLVED && to == IN_PROGRESS);
    }
}
