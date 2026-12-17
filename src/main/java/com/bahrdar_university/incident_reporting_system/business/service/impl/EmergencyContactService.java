package com.bahrdar_university.incident_reporting_system.business.service.impl;

import com.bahrdar_university.incident_reporting_system.business.dto.EmergencyContactDtos.*;
import com.bahrdar_university.incident_reporting_system.business.entity.EmergencyContact;
import com.bahrdar_university.incident_reporting_system.business.entity.User;
import com.bahrdar_university.incident_reporting_system.business.exception.ApiException;
import com.bahrdar_university.incident_reporting_system.business.validation.PhoneValidator;
import com.bahrdar_university.incident_reporting_system.business.repository.EmergencyContactRepository;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.IAuditLogService;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.IEmergencyContactService;
import com.bahrdar_university.incident_reporting_system.security.AccessPolicy;
import com.bahrdar_university.incident_reporting_system.security.CurrentUser;
import com.bahrdar_university.incident_reporting_system.security.UserPrincipal;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@AllArgsConstructor
@Service
public class EmergencyContactService implements IEmergencyContactService {

    private final EmergencyContactRepository contacts;
    private final CurrentUser currentUser;
    private final IAuditLogService auditLog;

    @Override
    @Transactional(readOnly = true)
    public List<EmergencyContactDto> list(boolean includeInactive) {
        List<EmergencyContact> list = includeInactive
                ? contacts.findAllByOrderByPriorityOrderAscNameAsc()
                : contacts.findByActiveTrueOrderByPriorityOrderAscNameAsc();
        return list.stream().map(EmergencyContactDto::from).toList();
    }

    @Override
    @Transactional
    public EmergencyContactDto create(UserPrincipal principal, EmergencyContactRequest req) {
        User admin = currentUser.load(principal);
        AccessPolicy.requireAdmin(admin, "Only administrators can manage emergency contacts.");

        EmergencyContact c = new EmergencyContact();
        applyFields(c, req);
        c.setActive(req.active() == null || req.active());
        EmergencyContact saved = contacts.save(c);
        auditLog.record(admin, "EMERGENCY_CONTACT_CREATED", "EMERGENCY_CONTACT",
                saved.getPublicId().toString(), "Created emergency contact " + saved.getName());
        return EmergencyContactDto.from(saved);
    }

    @Override
    @Transactional
    public EmergencyContactDto update(UserPrincipal principal, UUID id, EmergencyContactRequest req) {
        User admin = currentUser.load(principal);
        AccessPolicy.requireAdmin(admin, "Only administrators can manage emergency contacts.");

        EmergencyContact c = contacts.findByPublicId(id)
                .orElseThrow(() -> ApiException.notFound("Emergency contact not found."));
        applyFields(c, req);
        if (req.active() != null) {
            c.setActive(req.active());
        }
        EmergencyContact saved = contacts.save(c);
        auditLog.record(admin, "EMERGENCY_CONTACT_UPDATED", "EMERGENCY_CONTACT",
                saved.getPublicId().toString(), "Updated emergency contact " + saved.getName());
        return EmergencyContactDto.from(saved);
    }

    @Override
    @Transactional
    public void delete(UserPrincipal principal, UUID id) {
        User admin = currentUser.load(principal);
        AccessPolicy.requireAdmin(admin, "Only administrators can manage emergency contacts.");
        EmergencyContact c = contacts.findByPublicId(id)
                .orElseThrow(() -> ApiException.notFound("Emergency contact not found."));
        contacts.delete(c);
        auditLog.record(admin, "EMERGENCY_CONTACT_DELETED", "EMERGENCY_CONTACT",
                c.getPublicId().toString(), "Deleted emergency contact " + c.getName());
    }

    private static void applyFields(EmergencyContact c, EmergencyContactRequest req) {
        String phone = req.phone().trim();
        String alt = clean(req.alternatePhone());
        PhoneValidator.validateOrThrow(phone);
        PhoneValidator.validateOrThrow(alt);
        c.setName(req.name().trim());
        c.setDepartment(req.department().trim());
        c.setPhone(phone);
        c.setAlternatePhone(alt);
        c.setEmail(clean(req.email()));
        c.setAvailableHours(clean(req.availableHours()));
        c.setPriorityOrder(req.priorityOrder() == null ? 0 : req.priorityOrder());
    }

    private static String clean(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
