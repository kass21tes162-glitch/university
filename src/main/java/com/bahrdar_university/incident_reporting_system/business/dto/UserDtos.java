package com.bahrdar_university.incident_reporting_system.business.dto;

import com.bahrdar_university.incident_reporting_system.business.enums.AccountStatus;
import com.bahrdar_university.incident_reporting_system.business.enums.Job;
import com.bahrdar_university.incident_reporting_system.business.enums.Role;
import com.bahrdar_university.incident_reporting_system.business.entity.User;
import com.bahrdar_university.incident_reporting_system.business.validation.ValidPhone;
import jakarta.validation.constraints.*;

import java.time.LocalDateTime;
import java.util.UUID;

public final class UserDtos {

    private UserDtos() {
    }

    public static final String PASSWORD_RULE = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).{5,72}$";
    public static final String PASSWORD_MESSAGE =
            "Password must be 5-72 characters and include an uppercase letter, a lowercase letter and a digit";

    public record UserDto(UUID id, String fullName, String email, Role role, String roleLabel,
                          Job job, String jobLabel,
                          AccountStatus accountStatus, String phone, LocalDateTime createdAt) {
        public static UserDto from(User u) {
            Job effectiveJob = u.getJob() == null ? Job.OTHER : u.getJob();
            return new UserDto(u.getPublicId(), u.getFullName(), u.getEmail(), u.getRole(), u.getRole().getLabel(),
                    effectiveJob, effectiveJob.getLabel(),
                    u.getAccountStatus(), u.getPhone(), u.getCreatedAt());
        }
    }

    /** Minimal officer info for the assignment drop-down, with current workload. */
    public record OfficerDto(UUID id, String fullName, String email, long activeIncidents) {
    }

    public record RegisterRequest(
            @Size(min = 2, max = 100, message = "Full name must be 2-100 characters") String fullName,
            @NotBlank(message = "Email is required") @Email(message = "Enter a valid email address") @Size(max = 150) String email,
            @NotBlank(message = "Password is required") @Pattern(regexp = PASSWORD_RULE, message = PASSWORD_MESSAGE) String password,
            String confirmPassword,
            @NotNull(message = "Job is required") Job job,
            Role role,
            @ValidPhone String phone) {

        public RegisterRequest(String fullName, String email, String password, String confirmPassword,
                               Job job, String phone) {
            this(fullName, email, password, confirmPassword, job, null, phone);
        }
    }

    public record CreateUserRequest(
            @NotBlank(message = "Full name is required") @Size(min = 2, max = 100, message = "Full name must be 2-100 characters") String fullName,
            @NotBlank(message = "Email is required") @Email(message = "Enter a valid email address") @Size(max = 150) String email,
            @NotBlank(message = "Password is required") @Pattern(regexp = PASSWORD_RULE, message = PASSWORD_MESSAGE) String password,
            @NotNull(message = "Role is required") Role role,
            Job job,
            @ValidPhone String phone) {

        public CreateUserRequest(String fullName, String email, String password, Role role, String phone) {
            this(fullName, email, password, role, null, phone);
        }
    }

    public record UpdateUserRequest(
            @NotBlank(message = "Full name is required") @Size(min = 2, max = 100, message = "Full name must be 2-100 characters") String fullName,
            @ValidPhone String phone,
            @NotNull(message = "Role is required") Role role) {
    }

    public record StatusRequest(@NotNull(message = "Status is required") AccountStatus status) {
    }

    public record ResetPasswordRequest(
            @NotBlank(message = "Password is required") @Pattern(regexp = PASSWORD_RULE, message = PASSWORD_MESSAGE) String newPassword) {
    }

    public record ProfileUpdateRequest(
            @NotBlank(message = "Full name is required") @Size(min = 2, max = 100, message = "Full name must be 2-100 characters") String fullName,
            @ValidPhone String phone) {
    }

    public record ChangePasswordRequest(
            @NotBlank(message = "Current password is required") String currentPassword,
            @NotBlank(message = "New password is required") @Pattern(regexp = PASSWORD_RULE, message = PASSWORD_MESSAGE) String newPassword,
            @NotBlank(message = "Please confirm the new password") String confirmPassword) {
    }

    public record ForgotPasswordRequest(
            @NotBlank(message = "Email is required") @Email(message = "Enter a valid email address") @Size(max = 150) String email) {
    }

    public record ResetPasswordWithCodeRequest(
            @NotBlank(message = "Email is required") @Email(message = "Enter a valid email address") @Size(max = 150) String email,
            @NotBlank(message = "Reset code is required") @Size(min = 4, max = 64, message = "Enter a valid reset code") String code,
            @NotBlank(message = "New password is required") @Pattern(regexp = PASSWORD_RULE, message = PASSWORD_MESSAGE) String newPassword,
            @NotBlank(message = "Please confirm the new password") String confirmPassword) {
    }

    public record PasswordResetResponse(String message) {
    }

    public record AdminSendPasswordResetResponse(UUID userId, String email, boolean emailSent, String message) {
    }
}
