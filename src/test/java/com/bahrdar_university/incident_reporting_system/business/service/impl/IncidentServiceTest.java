package com.bahrdar_university.incident_reporting_system.business.service.impl;

import com.bahrdar_university.incident_reporting_system.business.dto.IncidentDtos.*;
import com.bahrdar_university.incident_reporting_system.business.entity.*;
import com.bahrdar_university.incident_reporting_system.business.enums.*;
import com.bahrdar_university.incident_reporting_system.business.exception.ApiException;
import com.bahrdar_university.incident_reporting_system.business.mapper.IncidentMapper;
import com.bahrdar_university.incident_reporting_system.business.model.ImageContent;
import com.bahrdar_university.incident_reporting_system.business.repository.*;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.IImageStorageService;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.INotificationService;
import com.bahrdar_university.incident_reporting_system.security.CurrentUser;
import com.bahrdar_university.incident_reporting_system.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IncidentServiceTest {

    @Mock private IncidentRepository incidents;
    @Mock private CategoryRepository categories;
    @Mock private UserRepository users;
    @Mock private IncidentImageRepository images;
    @Mock private IncidentAssignmentRepository assignments;
    @Mock private IncidentUpdateRepository updates;
    @Mock private INotificationService notifications;
    @Mock private IImageStorageService storage;

    private IncidentService service;

    @BeforeEach
    void setUp() {
        service = new IncidentService(
                incidents, categories, users, images, assignments, updates,
                notifications, storage, new IncidentMapper(), new CurrentUser(users));
    }

    private static User user(Long id, Role role) {
        User u = new User();
        u.setId(id);
        u.setFullName(role.name() + " " + id);
        u.setEmail(role.name().toLowerCase() + id + "@bahrdar.edu.et");
        u.setPasswordHash("hash");
        u.setRole(role);
        u.setAccountStatus(AccountStatus.ACTIVE);
        return u;
    }

    private static IncidentCategory category(Long id) {
        IncidentCategory c = new IncidentCategory();
        c.setId(id);
        c.setName("Facility damage");
        c.setActive(true);
        return c;
    }

    @Test
    void studentCanCreateIncidentAndRedactsPriorityInDetail() {
        User student = user(10L, Role.USER);
        UserPrincipal principal = new UserPrincipal(student);
        when(users.findById(10L)).thenReturn(Optional.of(student));
        when(categories.findById(1L)).thenReturn(Optional.of(category(1L)));
        when(storage.validate(null)).thenReturn(List.of());
        when(incidents.save(any(Incident.class))).thenAnswer(inv -> {
            Incident i = inv.getArgument(0);
            i.setId(42L);
            return i;
        });
        when(images.findByIncidentIdOrderByIdAsc(42L)).thenReturn(List.of());
        when(updates.findByIncidentIdAndVisibleToReporterTrueOrderByCreatedAtAscIdAsc(42L)).thenReturn(List.of());

        Detail detail = service.create(principal, new CreateRequest(
                1L, "Main Library", LocalDateTime.now().minusHours(1), "Broken window on second floor",
                11.5975, 37.3955), null);

        assertThat(detail.reference()).isEqualTo("INC-000042");
        assertThat(detail.status()).isEqualTo("SUBMITTED");
        assertThat(detail.priority()).isNull();
        assertThat(detail.latitude()).isEqualTo(11.5975);
        assertThat(detail.longitude()).isEqualTo(37.3955);
        verify(notifications).notifyUser(eq(student), any(Incident.class), contains("INC-000042"));
        verify(notifications).notifyAdmins(any(Incident.class), isNull(), contains("INC-000042"));

        assertThatThrownBy(() -> service.create(principal, new CreateRequest(
                1L, "Main Library", LocalDateTime.now().minusHours(1), "Broken window on second floor",
                11.5975, null), null))
                .isInstanceOf(ApiException.class)
                .hasMessage("Provide both latitude and longitude for Google Maps location.");
    }

    @Test
    void officerMustProvideNoteToResolveAndAdminClosesIncident() {
        User admin = user(1L, Role.ADMIN);
        User officer = user(2L, Role.OFFICER);
        User student = user(10L, Role.USER);

        Incident incident = new Incident();
        incident.setId(7L);
        incident.setReporter(student);
        incident.setCategory(category(1L));
        incident.setLocation("Dorm 3");
        incident.setIncidentDatetime(LocalDateTime.now().minusDays(1));
        incident.setDescription("Water pipe leak");
        incident.setStatus(IncidentStatus.IN_PROGRESS);
        incident.setAssignedOfficer(officer);

        UserPrincipal officerPrincipal = new UserPrincipal(officer);
        when(users.findById(2L)).thenReturn(Optional.of(officer));
        when(incidents.findWithDetailsByPublicId(incident.getPublicId())).thenReturn(Optional.of(incident));

        assertThatThrownBy(() -> service.changeStatus(officerPrincipal, incident.getPublicId(),
                new StatusChangeRequest(IncidentStatus.RESOLVED, "  ", true)))
                .isInstanceOf(ApiException.class)
                .hasMessage("Please add a note explaining this change.");

        when(incidents.save(incident)).thenReturn(incident);
        when(images.findByIncidentIdOrderByIdAsc(7L)).thenReturn(List.of());
        when(updates.findByIncidentIdOrderByCreatedAtAscIdAsc(7L)).thenReturn(List.of());
        when(assignments.findByIncidentIdOrderByAssignedAtDescIdDesc(7L)).thenReturn(List.of());

        Detail resolved = service.changeStatus(officerPrincipal, incident.getPublicId(),
                new StatusChangeRequest(IncidentStatus.RESOLVED, "Pipe repaired", true));
        assertThat(resolved.status()).isEqualTo("RESOLVED");

        UserPrincipal adminPrincipal = new UserPrincipal(admin);
        when(users.findById(1L)).thenReturn(Optional.of(admin));
        Detail closed = service.changeStatus(adminPrincipal, incident.getPublicId(),
                new StatusChangeRequest(IncidentStatus.CLOSED, null, true));
        assertThat(closed.status()).isEqualTo("CLOSED");
        assertThat(incident.getClosedAt()).isNotNull();
    }

    @Test
    void loadImageReturnsOriginalFileNameAndExportNeutralizesFormulas() {
        User admin = user(1L, Role.ADMIN);
        User student = user(10L, Role.USER);
        UserPrincipal adminPrincipal = new UserPrincipal(admin);

        Incident incident = new Incident();
        incident.setId(9L);
        incident.setReporter(student);
        incident.setCategory(category(1L));
        incident.setLocation("=CMD|'calc'!A0");
        incident.setIncidentDatetime(LocalDateTime.of(2026, 12, 5, 4, 0));
        incident.setDescription("Test desc");
        incident.setCreatedAt(LocalDateTime.of(2026, 12, 5, 4, 5));

        IncidentImage img = new IncidentImage(incident, "uuid-123.png", "evidence-photo.png", "image/png", 123L);
        when(users.findById(1L)).thenReturn(Optional.of(admin));
        when(incidents.findWithDetailsByPublicId(incident.getPublicId())).thenReturn(Optional.of(incident));
        when(images.findByPublicIdAndIncidentId(img.getPublicId(), 9L)).thenReturn(Optional.of(img));
        when(storage.load("uuid-123.png")).thenReturn(new ByteArrayResource(new byte[]{1, 2}));

        ImageContent content = service.loadImage(adminPrincipal, incident.getPublicId(), img.getPublicId());
        assertThat(content.fileName()).isEqualTo("evidence-photo.png");

        when(incidents.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(incident)));
        String csv = service.exportCsv(adminPrincipal, new Filter(null, null, null, null, null, null, null, null, null));
        assertThat(csv).contains("\"'=CMD|'calc'!A0\"");
    }

    @Test
    void urgentIncidentTriggersEmailAndSmsOnSubmitAndStatusChange() {
        User student = user(10L, Role.USER);
        User admin = user(1L, Role.ADMIN);
        UserPrincipal studentPrincipal = new UserPrincipal(student);
        UserPrincipal adminPrincipal = new UserPrincipal(admin);

        when(users.findById(10L)).thenReturn(Optional.of(student));
        when(users.findById(1L)).thenReturn(Optional.of(admin));
        when(categories.findById(1L)).thenReturn(Optional.of(category(1L)));
        when(storage.validate(null)).thenReturn(List.of());

        Incident[] holder = new Incident[1];
        when(incidents.save(any(Incident.class))).thenAnswer(inv -> {
            Incident i = inv.getArgument(0);
            if (i.getId() == null) {
                i.setId(88L);
            }
            holder[0] = i;
            return i;
        });
        when(images.findByIncidentIdOrderByIdAsc(88L)).thenReturn(List.of());
        when(updates.findByIncidentIdAndVisibleToReporterTrueOrderByCreatedAtAscIdAsc(88L)).thenReturn(List.of());
        when(updates.findByIncidentIdOrderByCreatedAtAscIdAsc(88L)).thenReturn(List.of());
        when(assignments.findByIncidentIdOrderByAssignedAtDescIdDesc(88L)).thenReturn(List.of());

        Detail created = service.create(studentPrincipal, new CreateRequest(
                1L, "Engineering Labs", LocalDateTime.now().minusMinutes(5),
                "Electrical smoke in lab room 204", 11.5985, 37.3970, true), null);

        assertThat(created.urgent()).isTrue();
        assertThat(created.priority()).isNull();
        assertThat(holder[0].getPriority()).isEqualTo(Priority.CRITICAL);
        verify(notifications).notifyUser(eq(student), any(Incident.class), contains("[URGENT]"));
        verify(notifications).notifyAdmins(any(Incident.class), isNull(), contains("[URGENT]"));
        verify(notifications).notifyUrgentIncidentSms(any(Incident.class), isNull(), eq(true), contains("INC-000088"));

        when(incidents.findWithDetailsByPublicId(holder[0].getPublicId())).thenReturn(Optional.of(holder[0]));
        Detail reviewed = service.changeStatus(adminPrincipal, holder[0].getPublicId(),
                new StatusChangeRequest(IncidentStatus.UNDER_REVIEW, "Checking immediately", true));

        assertThat(reviewed.status()).isEqualTo("UNDER_REVIEW");
        verify(notifications).notifyAdmins(eq(holder[0]), eq(1L), contains("Under Review"));
        verify(notifications).notifyUrgentIncidentSms(eq(holder[0]), eq(1L), eq(true), contains("Submitted -> Under Review"));
    }

    @Test
    void adminChangingPriorityToHighOrCriticalNotifiesOfficerAndStudentByEmailAndSms() {
        User admin = user(1L, Role.ADMIN);
        User officer = user(2L, Role.OFFICER);
        User student = user(10L, Role.USER);

        Incident incident = new Incident();
        incident.setId(91L);
        incident.setReporter(student);
        incident.setAssignedOfficer(officer);
        incident.setCategory(category(1L));
        incident.setLocation("Main Gate");
        incident.setIncidentDatetime(LocalDateTime.now().minusMinutes(20));
        incident.setDescription("Suspicious package near main gate");
        incident.setPriority(Priority.MEDIUM);
        incident.setStatus(IncidentStatus.ASSIGNED);

        UserPrincipal adminPrincipal = new UserPrincipal(admin);
        when(users.findById(1L)).thenReturn(Optional.of(admin));
        when(incidents.findWithDetailsByPublicId(incident.getPublicId())).thenReturn(Optional.of(incident));
        when(incidents.save(incident)).thenReturn(incident);
        when(images.findByIncidentIdOrderByIdAsc(91L)).thenReturn(List.of());
        when(updates.findByIncidentIdOrderByCreatedAtAscIdAsc(91L)).thenReturn(List.of());
        when(assignments.findByIncidentIdOrderByAssignedAtDescIdDesc(91L)).thenReturn(List.of());

        Detail high = service.setPriority(adminPrincipal, incident.getPublicId(), Priority.HIGH);
        assertThat(high.priority()).isEqualTo("HIGH");
        verify(notifications).notifyUser(eq(officer), eq(incident), contains("[URGENT] Priority of INC-000091"));
        verify(notifications).notifyUser(eq(student), eq(incident), contains("[URGENT] Your report INC-000091"));
        verify(notifications).notifyAdmins(eq(incident), eq(1L), contains("[URGENT] Priority of INC-000091"));
        verify(notifications).notifyUrgentIncidentSms(eq(incident), eq(1L), eq(true), contains("High priority"));

        Detail critical = service.setPriority(adminPrincipal, incident.getPublicId(), Priority.CRITICAL);
        assertThat(critical.priority()).isEqualTo("CRITICAL");
        verify(notifications).notifyUser(eq(officer), eq(incident), contains("Critical"));
        verify(notifications).notifyUser(eq(student), eq(incident), contains("Critical priority"));
        verify(notifications).notifyUrgentIncidentSms(eq(incident), eq(1L), eq(true), contains("Critical priority"));
    }

    @Test
    void adminChangingPriorityToLowDoesNotSendUrgentSmsOrStudentAlert() {
        User admin = user(1L, Role.ADMIN);
        User officer = user(2L, Role.OFFICER);
        User student = user(10L, Role.USER);

        Incident incident = new Incident();
        incident.setId(92L);
        incident.setReporter(student);
        incident.setAssignedOfficer(officer);
        incident.setCategory(category(1L));
        incident.setLocation("Dorm 2");
        incident.setIncidentDatetime(LocalDateTime.now().minusHours(1));
        incident.setDescription("Minor door hinge squeak");
        incident.setPriority(Priority.MEDIUM);
        incident.setStatus(IncidentStatus.ASSIGNED);

        UserPrincipal adminPrincipal = new UserPrincipal(admin);
        when(users.findById(1L)).thenReturn(Optional.of(admin));
        when(incidents.findWithDetailsByPublicId(incident.getPublicId())).thenReturn(Optional.of(incident));
        when(incidents.save(incident)).thenReturn(incident);
        when(images.findByIncidentIdOrderByIdAsc(92L)).thenReturn(List.of());
        when(updates.findByIncidentIdOrderByCreatedAtAscIdAsc(92L)).thenReturn(List.of());
        when(assignments.findByIncidentIdOrderByAssignedAtDescIdDesc(92L)).thenReturn(List.of());

        Detail low = service.setPriority(adminPrincipal, incident.getPublicId(), Priority.LOW);
        assertThat(low.priority()).isEqualTo("LOW");
        verify(notifications).notifyUser(eq(officer), eq(incident), eq("Priority of INC-000092 at Dorm 2 is now Low."));
        verify(notifications, never()).notifyUser(eq(student), any(), any());
        verify(notifications, never()).notifyUrgentIncidentSms(any(), any(), anyBoolean(), any());
    }

    @Test
    void anonymousIncidentSubmissionWorksWithoutReporterAndHidesIdentity() {
        User admin = user(1L, Role.ADMIN);
        UserPrincipal adminPrincipal = new UserPrincipal(admin);
        when(categories.findById(1L)).thenReturn(Optional.of(category(1L)));
        when(storage.validate(null)).thenReturn(List.of());
        Incident[] savedHolder = new Incident[1];
        when(incidents.save(any(Incident.class))).thenAnswer(inv -> {
            Incident i = inv.getArgument(0);
            i.setId(105L);
            i.setCreatedAt(LocalDateTime.of(2026, 12, 15, 22, 30));
            savedHolder[0] = i;
            return i;
        });

        AnonymousReportResponse res = service.createAnonymous(new CreateRequest(
                1L, "Main Gate", LocalDateTime.now().minusMinutes(10),
                "Suspicious unattended bag near gate", 11.5960, 37.3942, true, true), null);

        assertThat(res.reference()).isEqualTo("INC-000105");
        assertThat(res.anonymous()).isTrue();
        assertThat(res.urgent()).isTrue();
        assertThat(savedHolder[0].getReporter()).isNull();
        assertThat(savedHolder[0].isAnonymous()).isTrue();
        verify(notifications, never()).notifyUser(any(), any(), any());
        verify(notifications).notifyAdmins(eq(savedHolder[0]), isNull(), contains("anonymous"));
        verify(notifications).notifyUrgentIncidentSms(eq(savedHolder[0]), isNull(), eq(false), contains("INC-000105"));

        when(users.findById(1L)).thenReturn(Optional.of(admin));
        when(incidents.findWithDetailsByPublicId(savedHolder[0].getPublicId())).thenReturn(Optional.of(savedHolder[0]));
        when(images.findByIncidentIdOrderByIdAsc(105L)).thenReturn(List.of());
        when(updates.findByIncidentIdOrderByCreatedAtAscIdAsc(105L)).thenReturn(List.of());
        when(assignments.findByIncidentIdOrderByAssignedAtDescIdDesc(105L)).thenReturn(List.of());

        Detail adminView = service.get(adminPrincipal, savedHolder[0].getPublicId());
        assertThat(adminView.anonymous()).isTrue();
        assertThat(adminView.reporter()).isNull();
    }

    @Test
    void adminCanReopenClosedIncidentWithReasonWhilePreservingHistoryAndOfficerCannot() {
        User admin = user(1L, Role.ADMIN);
        User officer = user(2L, Role.OFFICER);
        User student = user(10L, Role.USER);

        Incident incident = new Incident();
        incident.setId(205L);
        incident.setReporter(student);
        incident.setAssignedOfficer(officer);
        incident.setCategory(category(1L));
        incident.setLocation("Main Gate");
        incident.setIncidentDatetime(LocalDateTime.now().minusDays(3));
        incident.setDescription("Broken turnstile access gate");
        incident.setStatus(IncidentStatus.CLOSED);
        incident.setClosedAt(LocalDateTime.now().minusDays(1));

        IncidentUpdate previousClosure = new IncidentUpdate(
                incident, admin, UpdateType.STATUS_CHANGE,
                IncidentStatus.CLOSED, "Status changed from Resolved to Closed.", true);

        UserPrincipal officerPrincipal = new UserPrincipal(officer);
        when(users.findById(2L)).thenReturn(Optional.of(officer));
        assertThatThrownBy(() -> service.reopen(officerPrincipal, incident.getPublicId(),
                new ReopenRequest("Trying to reopen as officer", true)))
                .isInstanceOf(ApiException.class)
                .hasMessage("Only administrators can reopen a closed report.");

        UserPrincipal adminPrincipal = new UserPrincipal(admin);
        when(users.findById(1L)).thenReturn(Optional.of(admin));
        when(incidents.findWithDetailsByPublicId(incident.getPublicId())).thenReturn(Optional.of(incident));

        assertThatThrownBy(() -> service.reopen(adminPrincipal, incident.getPublicId(),
                new ReopenRequest("   ", true)))
                .isInstanceOf(ApiException.class)
                .hasMessage("Please provide a reason for reopening this closed report.");

        when(incidents.save(incident)).thenReturn(incident);
        when(images.findByIncidentIdOrderByIdAsc(205L)).thenReturn(List.of());
        when(assignments.findByIncidentIdOrderByAssignedAtDescIdDesc(205L)).thenReturn(List.of());
        when(updates.findByIncidentIdOrderByCreatedAtAscIdAsc(205L)).thenReturn(List.of(previousClosure));

        Detail reopened = service.reopen(adminPrincipal, incident.getPublicId(),
                new ReopenRequest("New CCTV evidence submitted by security office", true));

        assertThat(reopened.status()).isEqualTo("UNDER_REVIEW");
        assertThat(reopened.closedAt()).isNull();
        assertThat(reopened.updates()).hasSize(1);
        assertThat(reopened.actions().canAssign()).isTrue();
        verify(updates, never()).delete(any());
        verify(updates, org.mockito.Mockito.times(2)).save(any(IncidentUpdate.class));
        verify(notifications).notifyUser(eq(student), eq(incident), contains("reopened"));
        verify(notifications).notifyUser(eq(officer), eq(incident), contains("reopened"));
    }
}
