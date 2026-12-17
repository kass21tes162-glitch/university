package com.bahrdar_university.incident_reporting_system.business.controller;

import com.bahrdar_university.incident_reporting_system.business.dto.AuditLogDtos.AuditLogDto;
import com.bahrdar_university.incident_reporting_system.business.dto.PageResponse;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.IAuditLogService;
import lombok.AllArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@AllArgsConstructor
@RestController
@RequestMapping("/api/admin/audit-logs")
@PreAuthorize("hasRole('ADMIN')")
public class AuditLogController {

    private final IAuditLogService auditLogs;

    @GetMapping
    public PageResponse<AuditLogDto> list(@RequestParam(name = "action", required = false) String action,
                                          @RequestParam(name = "entityType", required = false) String entityType,
                                          @RequestParam(name = "entityId", required = false) String entityId,
                                          @RequestParam(name = "page", defaultValue = "0") int page,
                                          @RequestParam(name = "size", defaultValue = "20") int size) {
        return auditLogs.search(action, entityType, entityId, page, size);
    }
}
