package com.bahrdar_university.incident_reporting_system.business.dto;

import com.bahrdar_university.incident_reporting_system.business.entity.EmergencyContact;
import com.bahrdar_university.incident_reporting_system.business.validation.ValidPhone;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public final class EmergencyContactDtos {

    private EmergencyContactDtos() {
    }

    public record EmergencyContactDto(
            UUID id,
            String name,
            String department,
            String phone,
            String alternatePhone,
            String email,
            String availableHours,
            int priorityOrder,
            boolean active) {

        public static EmergencyContactDto from(EmergencyContact c) {
            return new EmergencyContactDto(
                    c.getPublicId(),
                    c.getName(),
                    c.getDepartment(),
                    c.getPhone(),
                    c.getAlternatePhone(),
                    c.getEmail(),
                    c.getAvailableHours(),
                    c.getPriorityOrder(),
                    c.isActive());
        }
    }

    public record EmergencyContactRequest(
            @NotBlank(message = "Name is required") @Size(min = 2, max = 120) String name,
            @NotBlank(message = "Department is required") @Size(min = 2, max = 120) String department,
            @NotBlank(message = "Phone is required") @ValidPhone String phone,
            @ValidPhone String alternatePhone,
            @Email(message = "Enter a valid email address") @Size(max = 150) String email,
            @Size(max = 100) String availableHours,
            @Min(0) Integer priorityOrder,
            Boolean active) {
    }
}
