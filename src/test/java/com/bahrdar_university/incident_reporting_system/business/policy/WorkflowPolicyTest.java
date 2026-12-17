package com.bahrdar_university.incident_reporting_system.business.policy;

import com.bahrdar_university.incident_reporting_system.business.enums.IncidentStatus;
import com.bahrdar_university.incident_reporting_system.business.enums.Role;
import org.junit.jupiter.api.Test;

import static com.bahrdar_university.incident_reporting_system.business.enums.IncidentStatus.*;
import static org.assertj.core.api.Assertions.assertThat;

class WorkflowPolicyTest {

    @Test
    void adminAllowedTransitions() {
        assertThat(WorkflowPolicy.canTransition(Role.ADMIN, SUBMITTED, UNDER_REVIEW)).isTrue();
        assertThat(WorkflowPolicy.canTransition(Role.ADMIN, RESOLVED, CLOSED)).isTrue();
        assertThat(WorkflowPolicy.canTransition(Role.ADMIN, RESOLVED, IN_PROGRESS)).isTrue();
        assertThat(WorkflowPolicy.canTransition(Role.ADMIN, CLOSED, UNDER_REVIEW)).isTrue();

        assertThat(WorkflowPolicy.canTransition(Role.ADMIN, SUBMITTED, CLOSED)).isFalse();
        assertThat(WorkflowPolicy.canTransition(Role.ADMIN, ASSIGNED, IN_PROGRESS)).isFalse();
    }

    @Test
    void officerAllowedTransitions() {
        assertThat(WorkflowPolicy.canTransition(Role.OFFICER, ASSIGNED, IN_PROGRESS)).isTrue();
        assertThat(WorkflowPolicy.canTransition(Role.OFFICER, IN_PROGRESS, RESOLVED)).isTrue();

        assertThat(WorkflowPolicy.canTransition(Role.OFFICER, RESOLVED, CLOSED)).isFalse();
        assertThat(WorkflowPolicy.canTransition(Role.OFFICER, SUBMITTED, UNDER_REVIEW)).isFalse();
        assertThat(WorkflowPolicy.canTransition(Role.OFFICER, CLOSED, UNDER_REVIEW)).isFalse();
    }

    @Test
    void userHasNoTransitionsAndCannotAddNotes() {
        for (IncidentStatus from : IncidentStatus.values()) {
            assertThat(WorkflowPolicy.allowedTargets(Role.USER, from)).isEmpty();
            assertThat(WorkflowPolicy.canAddNote(Role.USER, from)).isFalse();
        }
    }

    @Test
    void noteRequirementAndAssignmentPolicies() {
        assertThat(WorkflowPolicy.noteRequired(IN_PROGRESS, RESOLVED)).isTrue();
        assertThat(WorkflowPolicy.noteRequired(RESOLVED, IN_PROGRESS)).isTrue();
        assertThat(WorkflowPolicy.noteRequired(CLOSED, UNDER_REVIEW)).isTrue();
        assertThat(WorkflowPolicy.noteRequired(SUBMITTED, UNDER_REVIEW)).isFalse();

        assertThat(WorkflowPolicy.canAssign(SUBMITTED)).isFalse();
        assertThat(WorkflowPolicy.canAssign(UNDER_REVIEW)).isTrue();
        assertThat(WorkflowPolicy.canAssign(ASSIGNED)).isTrue();
        assertThat(WorkflowPolicy.canAssign(IN_PROGRESS)).isTrue();
        assertThat(WorkflowPolicy.canAssign(RESOLVED)).isFalse();
        assertThat(WorkflowPolicy.canAssign(CLOSED)).isFalse();
    }
}
