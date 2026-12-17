package com.bahrdar_university.incident_reporting_system.business.service.interfaces;

import com.bahrdar_university.incident_reporting_system.business.dto.IncidentDtos.*;
import com.bahrdar_university.incident_reporting_system.business.dto.PageResponse;
import com.bahrdar_university.incident_reporting_system.business.enums.Priority;
import com.bahrdar_university.incident_reporting_system.security.UserPrincipal;
import com.bahrdar_university.incident_reporting_system.business.model.ImageContent;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

public interface IIncidentService {
    Detail create(UserPrincipal principal, CreateRequest req, List<MultipartFile> files);
    AnonymousReportResponse createAnonymous(CreateRequest req, List<MultipartFile> files);
    PageResponse<Summary> search(UserPrincipal principal, Filter filter, int page, int size);
    Detail get(UserPrincipal principal, UUID id);
    ImageContent loadImage(UserPrincipal principal, UUID incidentId, UUID imageId);
    String exportCsv(UserPrincipal principal, Filter filter);
    Detail changeStatus(UserPrincipal principal, UUID id, StatusChangeRequest req);
    Detail reopen(UserPrincipal principal, UUID id, ReopenRequest req);
    Detail assign(UserPrincipal principal, UUID id, AssignRequest req);
    Detail setPriority(UserPrincipal principal, UUID id, Priority priority);
    Detail setCategory(UserPrincipal principal, UUID id, Long categoryId);
    Detail addNote(UserPrincipal principal, UUID id, NoteRequest req);
    void delete(UserPrincipal principal, UUID id);
    int deleteExported(UserPrincipal principal, Filter filter);
}
