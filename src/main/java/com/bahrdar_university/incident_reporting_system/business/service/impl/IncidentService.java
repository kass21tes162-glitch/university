package com.bahrdar_university.incident_reporting_system.business.service.impl;

import com.bahrdar_university.incident_reporting_system.business.dto.IncidentDtos.*;
import com.bahrdar_university.incident_reporting_system.business.dto.PageResponse;
import com.bahrdar_university.incident_reporting_system.business.entity.*;
import com.bahrdar_university.incident_reporting_system.business.enums.*;
import com.bahrdar_university.incident_reporting_system.business.exception.ApiException;
import com.bahrdar_university.incident_reporting_system.business.repository.*;
import com.bahrdar_university.incident_reporting_system.business.util.CsvUtil;
import com.bahrdar_university.incident_reporting_system.security.AccessPolicy;
import com.bahrdar_university.incident_reporting_system.security.CurrentUser;
import com.bahrdar_university.incident_reporting_system.security.UserPrincipal;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.IAuditLogService;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.IImageStorageService;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.IIncidentService;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.INotificationService;
import com.bahrdar_university.incident_reporting_system.business.mapper.IncidentMapper;
import com.bahrdar_university.incident_reporting_system.business.model.ImageContent;
import com.bahrdar_university.incident_reporting_system.business.model.StoredImage;
import com.bahrdar_university.incident_reporting_system.business.model.ValidatedImage;
import com.bahrdar_university.incident_reporting_system.business.policy.WorkflowPolicy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Incident lifecycle: create, review, assign, progress, resolve, close.
 * Every method re-checks the caller's role and data scope on the server.
 */
@Service
public class IncidentService implements IIncidentService {

    private static final DateTimeFormatter CSV_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final int EXPORT_LIMIT = 5000;

    private final IncidentRepository incidents;
    private final CategoryRepository categories;
    private final UserRepository users;
    private final IncidentImageRepository images;
    private final IncidentAssignmentRepository assignments;
    private final IncidentUpdateRepository updates;
    private final INotificationService notifications;
    private final IImageStorageService storage;
    private final IncidentMapper mapper;
    private final CurrentUser currentUser;
    private final IAuditLogService auditLog;
    private final IncidentDeletionHelper deletionHelper;

    public IncidentService(IncidentRepository incidents, CategoryRepository categories, UserRepository users,
                           IncidentImageRepository images, IncidentAssignmentRepository assignments,
                           IncidentUpdateRepository updates, INotificationService notifications,
                           IImageStorageService storage, IncidentMapper mapper, CurrentUser currentUser) {
        this(incidents, categories, users, images, assignments, updates, notifications, storage, mapper, currentUser, null, null);
    }

    @Autowired
    public IncidentService(IncidentRepository incidents, CategoryRepository categories, UserRepository users,
                           IncidentImageRepository images, IncidentAssignmentRepository assignments,
                           IncidentUpdateRepository updates, INotificationService notifications,
                           IImageStorageService storage, IncidentMapper mapper, CurrentUser currentUser,
                           IAuditLogService auditLog, IncidentDeletionHelper deletionHelper) {
        this.incidents = incidents;
        this.categories = categories;
        this.users = users;
        this.images = images;
        this.assignments = assignments;
        this.updates = updates;
        this.notifications = notifications;
        this.storage = storage;
        this.mapper = mapper;
        this.currentUser = currentUser;
        this.auditLog = auditLog;
        this.deletionHelper = deletionHelper;
    }
    // ------------------------------------------------------------------ create

    @Transactional
    public Detail create(UserPrincipal principal, CreateRequest req, List<MultipartFile> files) {
        User reporter = currentUser.load(principal);
        AccessPolicy.requireRole(reporter, Role.USER, "Only users can submit incident reports.");
        boolean anonymous = Boolean.TRUE.equals(req.anonymous());
        Incident incident = persistNewIncident(anonymous ? null : reporter, anonymous, req, files);
        return toDetail(incident, reporter);
    }

    @Override
    @Transactional
    public AnonymousReportResponse createAnonymous(CreateRequest req, List<MultipartFile> files) {
        Incident incident = persistNewIncident(null, true, req, files);
        return new AnonymousReportResponse(
                incident.getPublicId(),
                incident.getReference(),
                incident.getCategory().getName(),
                incident.getLocation(),
                incident.getIncidentDatetime(),
                incident.getStatus().name(),
                incident.getStatus().getLabel(),
                isUrgent(incident),
                true,
                incident.getCreatedAt());
    }

    private Incident persistNewIncident(User reporter, boolean anonymous, CreateRequest req, List<MultipartFile> files) {
        IncidentCategory category = categories.findById(req.categoryId())
                .filter(IncidentCategory::isActive)
                .orElseThrow(() -> ApiException.badRequest("The selected category is not available."));
        if (req.incidentDatetime().isAfter(LocalDateTime.now().plusMinutes(5))) {
            throw ApiException.badRequest("The incident date and time cannot be in the future.");
        }
        if ((req.latitude() == null) != (req.longitude() == null)) {
            throw ApiException.badRequest("Provide both latitude and longitude for Google Maps location.");
        }
        // Validate all files first so nothing is written when any file is invalid.
        List<ValidatedImage> validated = storage.validate(files);

        boolean urgent = Boolean.TRUE.equals(req.urgent());

        Incident incident = new Incident();
        incident.setReporter(anonymous ? null : reporter);
        incident.setAnonymous(anonymous);
        incident.setCategory(category);
        incident.setLocation(req.location().trim());
        incident.setLatitude(req.latitude());
        incident.setLongitude(req.longitude());
        incident.setIncidentDatetime(req.incidentDatetime());
        incident.setDescription(req.description().trim());
        incident.setPriority(urgent ? Priority.CRITICAL : Priority.MEDIUM);
        incident.setStatus(IncidentStatus.SUBMITTED);
        incidents.save(incident);

        for (ValidatedImage v : validated) {
            StoredImage stored = storage.store(v);
            deleteFileIfTransactionFails(stored.storedFileName());
            images.save(new IncidentImage(incident, stored.storedFileName(), stored.originalName(),
                    stored.contentType(), stored.size()));
        }

        User updateActor = anonymous ? null : reporter;
        String submissionNote = urgent
                ? (anonymous ? "Urgent anonymous incident report submitted." : "Urgent incident report submitted.")
                : (anonymous ? "Anonymous incident report submitted." : "Incident report submitted.");
        addUpdate(incident, updateActor, UpdateType.SUBMISSION, submissionNote, true);

        String ref = incident.getReference();
        String tag = urgent ? "[URGENT] " : "";
        String reporterLabel = anonymous || reporter == null ? "an anonymous reporter" : reporter.getFullName();
        if (!anonymous && reporter != null) {
            notifications.notifyUser(reporter, incident,
                    tag + "Your report " + ref + " (" + category.getName() + " at " + incident.getLocation()
                            + ") was received and is waiting for review.");
        }
        notifications.notifyAdmins(incident, null,
                tag + "New " + (anonymous ? "anonymous " : "") + "incident " + ref + " (" + category.getName() + ") at "
                        + incident.getLocation() + " reported by " + reporterLabel + " needs review.");
        if (urgent) {
            notifications.notifyUrgentIncidentSms(incident, null, !anonymous,
                    "Urgent " + (anonymous ? "anonymous " : "") + "report " + ref + " (" + category.getName() + ") at "
                            + incident.getLocation() + " reported by " + reporterLabel + ". Immediate response required.");
        }
        recordAudit(updateActor, anonymous ? "ANONYMOUS_INCIDENT_CREATED" : "INCIDENT_CREATED", incident,
                (urgent ? "Submitted URGENT " : "Submitted ") + ref + " in " + category.getName());
        return incident;
    }

    private void deleteFileIfTransactionFails(String storedFileName) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        storage.deleteQuietly(storedFileName);
                    }
                }
            });
        }
    }

    // ------------------------------------------------------------------ read

    @Transactional(readOnly = true)
    public PageResponse<Summary> search(UserPrincipal principal, Filter filter, int page, int size) {
        User user = currentUser.load(principal);
        Specification<Incident> spec = buildSpec(user, filter);
        PageRequest pr = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 50), sortFor(filter.sort()));
        Page<Incident> result = incidents.findAll(spec, pr);
        return PageResponse.of(result, i -> mapper.toSummary(i, user.getRole()));
    }

    @Transactional(readOnly = true)
    public Detail get(UserPrincipal principal, UUID id) {
        User user = currentUser.load(principal);
        return toDetail(loadVisible(user, id), user);
    }

    @Transactional(readOnly = true)
    public ImageContent loadImage(UserPrincipal principal, UUID incidentId, UUID imageId) {
        User user = currentUser.load(principal);
        Incident incident = loadVisible(user, incidentId);
        IncidentImage image = images.findByPublicIdAndIncidentId(imageId, incident.getId())
                .orElseThrow(() -> ApiException.notFound("Image not found."));
        return new ImageContent(storage.load(image.getStoredFileName()), image.getContentType(),
                image.getOriginalFileName());
    }

    @Transactional
    public String exportCsv(UserPrincipal principal, Filter filter) {
        User user = currentUser.load(principal);
        AccessPolicy.requireAdmin(user, "Only administrators can export reports.");
        List<Incident> rows = incidents.findAll(buildSpec(user, filter),
                PageRequest.of(0, EXPORT_LIMIT, sortFor(filter.sort()))).getContent();
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF'); // BOM so Excel opens UTF-8 correctly
        sb.append(CsvUtil.row(List.of("Reference", "Category", "Location", "Incident date", "Priority", "Status",
                "Reporter", "Assigned officer", "Reported at", "Closed at")));
        LocalDateTime exportedAt = LocalDateTime.now();
        for (Incident i : rows) {
            sb.append(CsvUtil.row(List.of(
                    i.getReference(),
                    i.getCategory().getName(),
                    i.getLocation(),
                    i.getIncidentDatetime().format(CSV_TIME),
                    i.getPriority().getLabel(),
                    i.getStatus().getLabel(),
                    i.isAnonymous() || i.getReporter() == null ? "Anonymous" : i.getReporter().getFullName(),
                    i.getAssignedOfficer() == null ? "" : i.getAssignedOfficer().getFullName(),
                    i.getCreatedAt().format(CSV_TIME),
                    i.getClosedAt() == null ? "" : i.getClosedAt().format(CSV_TIME))));
            i.setExportedAt(exportedAt);
        }
        if (!rows.isEmpty()) {
            incidents.saveAll(rows);
            if (auditLog != null) {
                auditLog.record(user, "INCIDENTS_EXPORTED", "INCIDENT", null,
                        "Exported " + rows.size() + " incident(s) to Excel CSV");
            }
        }
        return sb.toString();
    }

    @Transactional
    public void delete(UserPrincipal principal, UUID id) {
        User admin = currentUser.load(principal);
        AccessPolicy.requireAdmin(admin, "Only administrators can delete incidents.");
        Incident incident = loadVisible(admin, id);
        if (!incident.isExported()) {
            throw ApiException.conflict("Export this incident to Excel (CSV) before deleting it.");
        }
        deleteIncidentInternal(admin, incident);
    }

    @Transactional
    public int deleteExported(UserPrincipal principal, Filter filter) {
        User admin = currentUser.load(principal);
        AccessPolicy.requireAdmin(admin, "Only administrators can delete incidents.");
        Filter safeFilter = filter == null ? new Filter(null, null, null, null, null, null, null, null, null) : filter;
        List<Incident> rows = incidents.findAll(buildSpec(admin, safeFilter).and(IncidentSpecs.exported()),
                PageRequest.of(0, EXPORT_LIMIT, sortFor(safeFilter.sort()))).getContent();
        for (Incident incident : rows) {
            deleteIncidentInternal(admin, incident);
        }
        return rows.size();
    }

    private void deleteIncidentInternal(User admin, Incident incident) {
        List<String> fileNames = images.findByIncidentIdOrderByIdAsc(incident.getId()).stream()
                .map(IncidentImage::getStoredFileName)
                .toList();
        String ref = incident.getReference();
        String publicId = incident.getPublicId().toString();
        Long adminId = admin.getId();
        if (deletionHelper != null) {
            deletionHelper.deleteIncidentGraph(incident.getId());
        } else {
            incidents.delete(incident);
        }
        deleteFilesAfterCommit(fileNames);
        if (auditLog != null) {
            User actor = users.findById(adminId).orElse(null);
            auditLog.record(actor, "INCIDENT_DELETED", "INCIDENT", publicId,
                    "Deleted exported incident " + ref);
        }
    }

    private void deleteFilesAfterCommit(List<String> fileNames) {
        if (fileNames.isEmpty()) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    fileNames.forEach(storage::deleteQuietly);
                }
            });
        } else {
            fileNames.forEach(storage::deleteQuietly);
        }
    }

    // ------------------------------------------------------------------ workflow

    @Override
    @Transactional
    public Detail reopen(UserPrincipal principal, UUID id, ReopenRequest req) {
        User actor = currentUser.load(principal);
        AccessPolicy.requireAdmin(actor, "Only administrators can reopen a closed report.");
        return changeStatus(principal, id,
                new StatusChangeRequest(IncidentStatus.UNDER_REVIEW, req.reason(), req.visibleToReporter()));
    }

    @Transactional
    public Detail changeStatus(UserPrincipal principal, UUID id, StatusChangeRequest req) {
        User actor = currentUser.load(principal);
        AccessPolicy.requireStaff(actor, "Users cannot change the status of a report.");
        Incident incident = loadVisible(actor, id);
        IncidentStatus from = incident.getStatus();
        IncidentStatus to = req.status();

        if (from == IncidentStatus.CLOSED) {
            AccessPolicy.requireAdmin(actor, "Only administrators can reopen a closed report.");
        }
        if (!WorkflowPolicy.canTransition(actor.getRole(), from, to)) {
            throw ApiException.conflict("This change is not allowed: " + from.getLabel() + " \u2192 " + to.getLabel() + ".");
        }
        String note = clean(req.note());
        if (WorkflowPolicy.noteRequired(from, to) && note == null) {
            String msg = from == IncidentStatus.CLOSED
                    ? "Please provide a reason for reopening this closed report."
                    : "Please add a note explaining this change.";
            throw ApiException.badRequest(msg);
        }

        incident.setStatus(to);
        if (to == IncidentStatus.CLOSED) {
            incident.setClosedAt(LocalDateTime.now());
        } else if (from == IncidentStatus.CLOSED) {
            incident.setClosedAt(null);
        }
        incidents.save(incident);

        boolean reopened = from == IncidentStatus.CLOSED;
        String summaryMessage = reopened
                ? "Report reopened from Closed to " + to.getLabel() + "."
                : "Status changed from " + from.getLabel() + " to " + to.getLabel() + ".";
        addUpdate(incident, actor, UpdateType.STATUS_CHANGE, summaryMessage, true, to);
        if (note != null) {
            boolean visible = req.visibleToReporter() == null || req.visibleToReporter();
            addUpdate(incident, actor, UpdateType.NOTE, note, visible, to);
        }
        notifyStatusChange(incident, actor, from, to);
        recordAudit(actor,
                reopened ? "INCIDENT_REOPENED" : "INCIDENT_STATUS_CHANGED",
                incident,
                from.name() + " -> " + to.name() + (reopened && note != null ? " (" + note + ")" : ""));
        return toDetail(incident, actor);
    }

    private void notifyStatusChange(Incident incident, User actor, IncidentStatus from, IncidentStatus to) {
        String ref = incident.getReference();
        User reporter = incident.getReporter();
        User officer = incident.getAssignedOfficer();
        boolean urgent = isUrgent(incident);
        String tag = urgent ? "[URGENT] " : "";
        switch (to) {
            case UNDER_REVIEW -> {
                if (from == IncidentStatus.CLOSED) {
                    notifications.notifyUser(reporter, incident,
                            tag + "Your previously closed report " + ref + " was reopened and is under review.");
                    notifications.notifyUser(officer, incident,
                            tag + "Closed report " + ref + " was reopened by an administrator.");
                    notifications.notifyAdmins(incident, actor.getId(),
                            tag + actor.getFullName() + " reopened closed report " + ref + ".");
                } else {
                    notifications.notifyUser(reporter, incident,
                            tag + "Your report " + ref + " is now under review.");
                    notifications.notifyAdmins(incident, actor.getId(),
                            tag + actor.getFullName() + " moved " + ref + " to Under Review.");
                }
            }
            case IN_PROGRESS -> {
                if (from == IncidentStatus.RESOLVED) {
                    notifications.notifyUser(officer, incident,
                            tag + ref + " was sent back for further work. Check the administrator's note.");
                    notifications.notifyUser(reporter, incident,
                            tag + "Work on your report " + ref + " has resumed.");
                    notifications.notifyAdmins(incident, actor.getId(),
                            tag + actor.getFullName() + " sent " + ref + " back to In Progress.");
                } else {
                    notifications.notifyUser(reporter, incident,
                            tag + "Work has started on your report " + ref + ".");
                    notifications.notifyAdmins(incident, actor.getId(),
                            tag + actor.getFullName() + " started work on " + ref + ".");
                }
            }
            case RESOLVED -> {
                notifications.notifyUser(reporter, incident,
                        tag + "Your report " + ref + " was marked as resolved.");
                notifications.notifyAdmins(incident, actor.getId(),
                        tag + actor.getFullName() + " completed " + ref + " and it is ready for your review.");
            }
            case CLOSED -> {
                notifications.notifyUser(reporter, incident,
                        tag + "Your report " + ref + " has been closed.");
                notifications.notifyUser(officer, incident,
                        tag + ref + " was closed by the administrator.");
                notifications.notifyAdmins(incident, actor.getId(),
                        tag + actor.getFullName() + " closed " + ref + ".");
            }
            default -> {
            }
        }
        if (urgent) {
            notifications.notifyUrgentIncidentSms(incident, actor.getId(), true,
                    "Urgent incident " + ref + " status changed: " + from.getLabel() + " -> " + to.getLabel() + ".");
        }
    }

    @Transactional
    public Detail assign(UserPrincipal principal, UUID id, AssignRequest req) {
        User admin = currentUser.load(principal);
        AccessPolicy.requireAdmin(admin, "Only administrators can perform this action.");
        Incident incident = loadVisible(admin, id);

        if (!WorkflowPolicy.canAssign(incident.getStatus())) {
            String hint = incident.getStatus() == IncidentStatus.SUBMITTED
                    ? "Start the review first, then assign an officer."
                    : "Resolved or closed incidents cannot be assigned.";
            throw ApiException.conflict(hint);
        }
        User officer = users.findByPublicId(req.officerId())
                .filter(u -> u.getRole() == Role.OFFICER && u.isActive())
                .orElseThrow(() -> ApiException.badRequest("The selected officer is not available."));
        User previous = incident.getAssignedOfficer();
        if (previous != null && previous.getId().equals(officer.getId())
                && incident.getStatus() == IncidentStatus.ASSIGNED) {
            throw ApiException.conflict("This incident is already assigned to that officer.");
        }

        String note = clean(req.note());
        incident.setAssignedOfficer(officer);
        incident.setStatus(IncidentStatus.ASSIGNED);
        incidents.save(incident);
        assignments.save(new IncidentAssignment(incident, officer, admin, note));

        addUpdate(incident, admin, UpdateType.ASSIGNMENT,
                previous == null ? "Assigned to a security officer." : "Reassigned to a security officer.", true,
                IncidentStatus.ASSIGNED);
        if (note != null) {
            addUpdate(incident, admin, UpdateType.NOTE, "Assignment instructions: " + note, false,
                    IncidentStatus.ASSIGNED);
        }

        String ref = incident.getReference();
        boolean urgent = isUrgent(incident);
        String tag = urgent ? "[URGENT] " : "";
        notifications.notifyUser(officer, incident, tag + "You were assigned to " + ref + " ("
                + incident.getCategory().getName() + ").");
        notifications.notifyUser(incident.getReporter(), incident,
                tag + "Your report " + ref + " was assigned to a security officer.");
        notifications.notifyAdmins(incident, admin.getId(),
                tag + ref + " was assigned to " + officer.getFullName() + ".");
        if (previous != null && !previous.getId().equals(officer.getId())) {
            notifications.notifyUser(previous, incident, ref + " was reassigned to another officer.");
        }
        if (urgent) {
            notifications.notifyUserSms(officer, incident,
                    "Assigned urgent incident " + ref + " (" + incident.getCategory().getName() + ") at "
                            + incident.getLocation() + ". Please respond immediately.");
            if (!incident.isAnonymous() && incident.getReporter() != null) {
                notifications.notifyUserSms(incident.getReporter(), incident,
                        "Your urgent report " + ref + " was assigned to security officer " + officer.getFullName() + ".");
            }
            notifications.notifyUrgentIncidentSms(incident, admin.getId(), false,
                    "Urgent incident " + ref + " assigned to " + officer.getFullName()
                            + " at " + incident.getLocation() + ".");
        }
        recordAudit(admin, "INCIDENT_ASSIGNED", incident, "Assigned " + ref + " to " + officer.getEmail());
        return toDetail(incident, admin);
    }

    @Transactional
    public Detail setPriority(UserPrincipal principal, UUID id, Priority priority) {
        User admin = currentUser.load(principal);
        AccessPolicy.requireAdmin(admin, "Only administrators can perform this action.");
        Incident incident = loadVisible(admin, id);
        if (!WorkflowPolicy.canEditTriage(incident.getStatus())) {
            throw ApiException.conflict("Closed incidents cannot be changed.");
        }
        Priority old = incident.getPriority();
        if (old == priority) {
            throw ApiException.badRequest("The priority is already " + priority.getLabel() + ".");
        }
        incident.setPriority(priority);
        incidents.save(incident);
        addUpdate(incident, admin, UpdateType.PRIORITY_CHANGE,
                "Priority changed from " + old.getLabel() + " to " + priority.getLabel() + ".", false);
        String ref = incident.getReference();
        boolean urgent = isUrgent(incident);
        String tag = urgent ? "[URGENT] " : "";
        notifications.notifyUser(incident.getAssignedOfficer(), incident,
                tag + "Priority of " + ref + " at " + incident.getLocation() + " is now " + priority.getLabel() + ".");
        if (urgent) {
            notifications.notifyUser(incident.getReporter(), incident,
                    "[URGENT] Your report " + ref + " at " + incident.getLocation()
                            + " was marked as " + priority.getLabel() + " priority for immediate attention.");
            String urgentMsg = "[URGENT] Priority of " + ref + " at "
                    + incident.getLocation() + " was set to " + priority.getLabel() + ".";
            notifications.notifyAdmins(incident, admin.getId(), urgentMsg);
            notifications.notifyUrgentIncidentSms(incident, admin.getId(), true,
                    "Incident " + ref + " marked " + priority.getLabel()
                            + " priority at " + incident.getLocation() + ".");
        }
        recordAudit(admin, "INCIDENT_PRIORITY_CHANGED", incident, old.name() + " -> " + priority.name());
        return toDetail(incident, admin);
    }

    @Transactional
    public Detail setCategory(UserPrincipal principal, UUID id, Long categoryId) {
        User admin = currentUser.load(principal);
        AccessPolicy.requireAdmin(admin, "Only administrators can perform this action.");
        Incident incident = loadVisible(admin, id);
        if (!WorkflowPolicy.canEditTriage(incident.getStatus())) {
            throw ApiException.conflict("Closed incidents cannot be changed.");
        }
        IncidentCategory category = categories.findById(categoryId)
                .filter(IncidentCategory::isActive)
                .orElseThrow(() -> ApiException.badRequest("The selected category is not available."));
        if (incident.getCategory().getId().equals(category.getId())) {
            throw ApiException.badRequest("The incident already has this category.");
        }
        String oldName = incident.getCategory().getName();
        incident.setCategory(category);
        incidents.save(incident);
        addUpdate(incident, admin, UpdateType.CATEGORY_CHANGE,
                "Category changed from " + oldName + " to " + category.getName() + ".", true);
        recordAudit(admin, "INCIDENT_CATEGORY_CHANGED", incident, oldName + " -> " + category.getName());
        return toDetail(incident, admin);
    }

    @Transactional
    public Detail addNote(UserPrincipal principal, UUID id, NoteRequest req) {
        User actor = currentUser.load(principal);
        Incident incident = loadVisible(actor, id);
        if (!WorkflowPolicy.canAddNote(actor.getRole(), incident.getStatus())) {
            throw ApiException.conflict("Notes cannot be added to this incident in its current status.");
        }
        boolean visible = req.visibleToReporter() != null && req.visibleToReporter();
        addUpdate(incident, actor, UpdateType.NOTE, req.note().trim(), visible);
        if (visible) {
            notifications.notifyUser(incident.getReporter(), incident,
                    "There is a new update on your report " + incident.getReference() + ".");
        }
        if (actor.getRole() == Role.OFFICER) {
            notifications.notifyAdmins(incident, actor.getId(),
                    actor.getFullName() + " added a progress note to " + incident.getReference() + ".");
        } else {
            notifications.notifyUser(incident.getAssignedOfficer(), incident,
                    "The administrator added a note to " + incident.getReference() + ".");
        }
        return toDetail(incident, actor);
    }

    // ------------------------------------------------------------------ helpers

    private Specification<Incident> buildSpec(User user, Filter f) {
        boolean staff = AccessPolicy.isStaff(user);
        Specification<Incident> spec = IncidentSpecs.scopedTo(user.getRole(), user.getId());
        if (f.status() != null) {
            spec = spec.and(IncidentSpecs.hasStatus(f.status()));
        }
        if (f.priority() != null && staff) {
            spec = spec.and(IncidentSpecs.hasPriority(f.priority()));
        }
        if (f.categoryId() != null) {
            spec = spec.and(IncidentSpecs.hasCategory(f.categoryId()));
        }
        if (AccessPolicy.isAdmin(user)) {
            if (f.officerId() != null) {
                spec = spec.and(IncidentSpecs.assignedTo(f.officerId()));
            }
            if (Boolean.TRUE.equals(f.unassigned())) {
                spec = spec.and(IncidentSpecs.unassigned());
            }
        }
        Specification<Incident> keyword = IncidentSpecs.keyword(f.q(), staff);
        if (keyword != null) {
            spec = spec.and(keyword);
        }
        if (f.from() != null) {
            spec = spec.and(IncidentSpecs.createdFrom(f.from()));
        }
        if (f.to() != null) {
            spec = spec.and(IncidentSpecs.createdTo(f.to()));
        }
        return spec;
    }

    private static Sort sortFor(String sort) {
        String key = sort == null ? "newest" : sort;
        return switch (key) {
            case "oldest" -> Sort.by(Sort.Direction.ASC, "createdAt").and(Sort.by(Sort.Direction.ASC, "id"));
            case "updated" -> Sort.by(Sort.Direction.DESC, "updatedAt").and(Sort.by(Sort.Direction.DESC, "id"));
            default -> Sort.by(Sort.Direction.DESC, "createdAt").and(Sort.by(Sort.Direction.DESC, "id"));
        };
    }

    /** Object-level authorization delegated to AccessPolicy. */
    private Incident loadVisible(User viewer, UUID publicId) {
        Incident incident = incidents.findWithDetailsByPublicId(publicId)
                .orElseThrow(() -> ApiException.notFound("Incident not found."));
        return AccessPolicy.requireVisibleIncident(viewer, incident);
    }

    private void addUpdate(Incident incident, User actor, UpdateType type, String text, boolean visible) {
        addUpdate(incident, actor, type, text, visible, incident.getStatus());
    }

    private void addUpdate(Incident incident, User actor, UpdateType type, String text, boolean visible,
                           IncidentStatus status) {
        updates.save(new IncidentUpdate(incident, actor, type, status, text, visible));
    }

    private static String clean(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private void recordAudit(User actor, String action, Incident incident, String details) {
        if (auditLog != null) {
            auditLog.record(actor, action, "INCIDENT", incident.getPublicId().toString(), details);
        }
    }

    private Detail toDetail(Incident i, User viewer) {
        boolean reporterUser = viewer.getRole() == Role.USER;

        List<ImageDto> imageDtos = images.findByIncidentIdOrderByIdAsc(i.getId()).stream()
                .map(im -> new ImageDto(im.getPublicId(), im.getOriginalFileName(), im.getContentType(), im.getSizeBytes(),
                        "/api/incidents/" + i.getPublicId() + "/images/" + im.getPublicId()))
                .toList();

        List<IncidentUpdate> rawUpdates = reporterUser
                ? updates.findByIncidentIdAndVisibleToReporterTrueOrderByCreatedAtAscIdAsc(i.getId())
                : updates.findByIncidentIdOrderByCreatedAtAscIdAsc(i.getId());
        List<UpdateDto> updateDtos = rawUpdates.stream().map(u -> toUpdateDto(u, viewer)).toList();

        List<AssignmentDto> assignmentDtos = reporterUser ? List.of()
                : assignments.findByIncidentIdOrderByAssignedAtDescIdDesc(i.getId()).stream()
                .map(a -> new AssignmentDto(a.getId(), a.getOfficer().getFullName(), a.getAssignedBy().getFullName(),
                        a.getNote(), a.getAssignedAt()))
                .toList();

        User reporter = i.isAnonymous() ? null : i.getReporter();
        User officer = i.getAssignedOfficer();
        return new Detail(
                i.getPublicId(), i.getReference(),
                new CategoryRef(i.getCategory().getId(), i.getCategory().getName()),
                i.getLocation(), i.getLatitude(), i.getLongitude(), i.getIncidentDatetime(), i.getDescription(),
                reporterUser ? null : i.getPriority().name(),
                reporterUser ? null : i.getPriority().getLabel(),
                isUrgent(i),
                i.isAnonymous(),
                i.getStatus().name(), i.getStatus().getLabel(),
                i.getCreatedAt(), i.getUpdatedAt(), i.getClosedAt(),
                reporterUser ? null : i.getExportedAt(),
                reporterUser || reporter == null ? null
                        : new Person(reporter.getPublicId(), reporter.getFullName(), reporter.getEmail(), reporter.getPhone()),
                reporterUser || officer == null ? null
                        : new Person(officer.getPublicId(), officer.getFullName(), officer.getEmail(), officer.getPhone()),
                officer != null,
                imageDtos, updateDtos, assignmentDtos, actionsFor(viewer, i));
    }

    private static boolean isUrgent(Incident incident) {
        return incident.getPriority() == Priority.HIGH || incident.getPriority() == Priority.CRITICAL;
    }

    private UpdateDto toUpdateDto(IncidentUpdate u, User viewer) {
        boolean reporterUser = viewer.getRole() == Role.USER;
        String author;
        String authorRole;
        User authorUser = u.getUpdatedBy();
        if (authorUser == null) {
            author = "Anonymous Reporter";
            authorRole = "";
        } else if (reporterUser) {
            author = authorUser.getId().equals(viewer.getId()) ? "You" : "BiT Security Team";
            authorRole = "";
        } else {
            author = authorUser.getFullName();
            authorRole = authorUser.getRole().getLabel();
        }
        return new UpdateDto(u.getId(), u.getUpdateType().name(), u.getStatus().name(), u.getStatus().getLabel(),
                u.getUpdateNote(), u.isVisibleToReporter(), author, authorRole, u.getCreatedAt());
    }

    private Actions actionsFor(User viewer, Incident i) {
        IncidentStatus status = i.getStatus();
        Role role = viewer.getRole();
        boolean isAdmin = AccessPolicy.isAdmin(viewer);
        boolean ownsAsOfficer = AccessPolicy.isAssignedOfficer(viewer, i);

        List<StatusOption> transitions = new ArrayList<>();
        if (isAdmin || ownsAsOfficer) {
            for (IncidentStatus to : WorkflowPolicy.allowedTargets(role, status)) {
                transitions.add(new StatusOption(to.name(), to.getLabel()));
            }
        }
        return new Actions(transitions,
                isAdmin && WorkflowPolicy.canAssign(status),
                (isAdmin || ownsAsOfficer) && WorkflowPolicy.canAddNote(role, status),
                isAdmin && WorkflowPolicy.canEditTriage(status),
                isAdmin && WorkflowPolicy.canEditTriage(status),
                isAdmin && i.isExported());
    }
}