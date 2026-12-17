package com.bahrdar_university.incident_reporting_system.business.service.impl;

import com.bahrdar_university.incident_reporting_system.business.dto.PageResponse;
import com.bahrdar_university.incident_reporting_system.business.dto.UserDtos.*;
import com.bahrdar_university.incident_reporting_system.business.entity.PasswordResetToken;
import com.bahrdar_university.incident_reporting_system.business.enums.AccountStatus;
import com.bahrdar_university.incident_reporting_system.business.enums.IncidentStatus;
import com.bahrdar_university.incident_reporting_system.business.enums.Job;
import com.bahrdar_university.incident_reporting_system.business.enums.Role;
import com.bahrdar_university.incident_reporting_system.business.entity.User;
import com.bahrdar_university.incident_reporting_system.business.exception.ApiException;
import com.bahrdar_university.incident_reporting_system.business.validation.PhoneValidator;
import com.bahrdar_university.incident_reporting_system.business.repository.IncidentRepository;
import com.bahrdar_university.incident_reporting_system.business.repository.PasswordResetTokenRepository;
import com.bahrdar_university.incident_reporting_system.business.repository.UserRepository;
import com.bahrdar_university.incident_reporting_system.business.repository.UserSpecs;
import com.bahrdar_university.incident_reporting_system.security.CurrentUser;
import com.bahrdar_university.incident_reporting_system.security.UserPrincipal;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.IAuditLogService;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.IEmailNotificationService;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.INotificationService;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.IUserService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class UserService implements IUserService {

    private static final Set<IncidentStatus> ACTIVE_WORK = EnumSet.of(IncidentStatus.ASSIGNED, IncidentStatus.IN_PROGRESS);
    private static final String DEFAULT_DOMAINS = "";
    private static final int MAX_RESET_ATTEMPTS = 5;
    private static final int DEFAULT_RESET_EXPIRY_MINUTES = 15;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final UserRepository users;
    private final IncidentRepository incidents;
    private final PasswordEncoder encoder;
    private final CurrentUser currentUser;
    private final List<String> allowedEmailDomains;
    private final IAuditLogService auditLog;
    private final PasswordResetTokenRepository passwordResetTokens;
    private final IEmailNotificationService emailService;
    private final INotificationService notificationService;
    private final int passwordResetExpirationMinutes;

    public UserService(UserRepository users, IncidentRepository incidents, PasswordEncoder encoder, CurrentUser currentUser) {
        this(users, incidents, encoder, currentUser, DEFAULT_DOMAINS, null, null, null, null, DEFAULT_RESET_EXPIRY_MINUTES);
    }

    public UserService(UserRepository users, IncidentRepository incidents, PasswordEncoder encoder,
                       CurrentUser currentUser, String allowedDomains) {
        this(users, incidents, encoder, currentUser, allowedDomains, null, null, null, null, DEFAULT_RESET_EXPIRY_MINUTES);
    }

    @Autowired
    public UserService(UserRepository users, IncidentRepository incidents, PasswordEncoder encoder,
                       CurrentUser currentUser,
                       @Value("${ucsirs.auth.allowed-email-domains:" + DEFAULT_DOMAINS + "}") String allowedDomains,
                       IAuditLogService auditLog,
                       PasswordResetTokenRepository passwordResetTokens,
                       IEmailNotificationService emailService,
                       INotificationService notificationService,
                       @Value("${ucsirs.auth.password-reset-expiration-minutes:15}") int passwordResetExpirationMinutes) {
        this.users = users;
        this.incidents = incidents;
        this.encoder = encoder;
        this.currentUser = currentUser;
        this.auditLog = auditLog;
        this.passwordResetTokens = passwordResetTokens;
        this.emailService = emailService;
        this.notificationService = notificationService;
        this.passwordResetExpirationMinutes = Math.max(1, passwordResetExpirationMinutes);
        this.allowedEmailDomains = Arrays.stream(allowedDomains.split(","))
                .map(s -> s.trim().toLowerCase(Locale.ROOT).replaceFirst("^@", ""))
                .filter(s -> !s.isEmpty())
                .toList();
    }


    // ---------- public self-registration (USER role only) ----------

    @Transactional
    public UserDto register(RegisterRequest r) {
        if (r.role() != null && r.role() != Role.USER) {
            throw ApiException.forbidden("Self-registration is only allowed for the USER role. Officers must be registered by an administrator.");
        }
        if (r.confirmPassword() != null && !r.password().equals(r.confirmPassword())) {
            throw ApiException.badRequest("Passwords do not match.");
        }
        String fullName = blankToNull(r.fullName());
        if (fullName == null) {
            fullName = deriveNameFromEmail(r.email());
        }
        return UserDto.from(createUser(fullName, r.email(), r.password(), Role.USER, r.job(), r.phone()));
    }

    // ---------- administrator operations ----------

    @Transactional
    public UserDto adminCreate(CreateUserRequest r) {
        Job effectiveJob = r.job() != null ? r.job() : (r.role() == Role.USER ? Job.STUDENT : Job.OTHER);
        return UserDto.from(createUser(r.fullName(), r.email(), r.password(), r.role(), effectiveJob, r.phone()));
    }

    @Transactional(readOnly = true)
    public PageResponse<UserDto> search(String q, Role role, AccountStatus status, int page, int size) {
        PageRequest pr = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, 100),
                Sort.by(Sort.Direction.ASC, "fullName").and(Sort.by("id")));
        return PageResponse.of(users.findAll(UserSpecs.filter(q, role, status), pr), UserDto::from);
    }

    @Transactional(readOnly = true)
    public UserDto get(UUID id) {
        return UserDto.from(find(id));
    }

    @Transactional
    public UserDto adminUpdate(UserPrincipal actor, UUID id, UpdateUserRequest r) {
        User target = find(id);
        boolean roleChange = target.getRole() != r.role();
        if (roleChange) {
            if (target.getId().equals(actor.getId())) {
                throw ApiException.conflict("You cannot change your own role.");
            }
            if (target.getRole() == Role.USER || r.role() == Role.USER) {
                throw ApiException.badRequest("User accounts cannot be converted to or from staff roles.");
            }
            if (target.getRole() == Role.OFFICER && incidents.countByAssignedOfficerIdAndStatusIn(target.getId(), ACTIVE_WORK) > 0) {
                throw ApiException.conflict("This officer still has active incidents. Reassign them first.");
            }
            if (target.getRole() == Role.ADMIN) {
                requireAnotherActiveAdmin(target);
            }
            target.setRole(r.role());
        }
        String cleanPhone = blankToNull(r.phone());
        PhoneValidator.validateOrThrow(cleanPhone);
        target.setFullName(r.fullName().trim());
        target.setPhone(cleanPhone);
        User saved = users.save(target);
        recordAudit(null, "USER_UPDATED", saved, "Updated user " + saved.getEmail() + " role=" + saved.getRole().name());
        return UserDto.from(saved);
    }

    @Transactional
    public UserDto setStatus(UserPrincipal actor, UUID id, AccountStatus status) {
        User target = find(id);
        if (target.getAccountStatus() == status) {
            return UserDto.from(target);
        }
        if (status == AccountStatus.INACTIVE) {
            if (target.getId().equals(actor.getId())) {
                throw ApiException.conflict("You cannot deactivate your own account.");
            }
            if (target.getRole() == Role.ADMIN) {
                requireAnotherActiveAdmin(target);
            }
        }
        target.setAccountStatus(status);
        User saved = users.save(target);
        recordAudit(null, "USER_STATUS_CHANGED", saved, "Status -> " + status.name());
        return UserDto.from(saved);
    }

    @Transactional
    public void resetPassword(UUID id, String newPassword) {
        User target = find(id);
        target.setPasswordHash(encoder.encode(newPassword));
        target.bumpSessionVersion();
        users.save(target);
        dispatchPasswordChangedEmailAfterCommit(target);
    }

    @Transactional(readOnly = true)
    public List<OfficerDto> activeOfficers() {
        return users.findByRoleAndAccountStatusOrderByFullNameAsc(Role.OFFICER, AccountStatus.ACTIVE).stream()
                .map(o -> new OfficerDto(o.getPublicId(), o.getFullName(), o.getEmail(),
                        incidents.countByAssignedOfficerIdAndStatusIn(o.getId(), ACTIVE_WORK)))
                .toList();
    }

    // ---------- profile (any authenticated user, own data only) ----------

    @Transactional(readOnly = true)
    public UserDto me(UserPrincipal principal) {
        return UserDto.from(currentUser.load(principal));
    }

    @Transactional
    public UserDto updateProfile(UserPrincipal principal, ProfileUpdateRequest r) {
        User u = currentUser.load(principal);
        String cleanPhone = blankToNull(r.phone());
        PhoneValidator.validateOrThrow(cleanPhone);
        u.setFullName(r.fullName().trim());
        u.setPhone(cleanPhone);
        return UserDto.from(users.save(u));
    }

    @Transactional
    public void changePassword(UserPrincipal principal, ChangePasswordRequest r) {
        User u = currentUser.load(principal);
        if (!encoder.matches(r.currentPassword(), u.getPasswordHash())) {
            throw ApiException.badRequest("Current password is incorrect.");
        }
        if (!r.newPassword().equals(r.confirmPassword())) {
            throw ApiException.badRequest("New passwords do not match.");
        }
        if (encoder.matches(r.newPassword(), u.getPasswordHash())) {
            throw ApiException.badRequest("The new password must be different from the current one.");
        }
        u.setPasswordHash(encoder.encode(r.newPassword()));
        u.bumpSessionVersion();
        users.save(u);
        dispatchPasswordChangedEmailAfterCommit(u);
    }

    // ---------- password reset via email ----------

    @Override
    @Transactional
    public PasswordResetResponse requestPasswordReset(ForgotPasswordRequest r) {
        String normalized = r.email().trim().toLowerCase(Locale.ROOT);
        users.findByEmailIgnoreCase(normalized).filter(User::isActive).ifPresent(user -> {
            String code = issueResetToken(user, false);
            recordAudit(user, "PASSWORD_RESET_REQUESTED", user, "Password reset requested for " + user.getEmail());
            if (notificationService != null) {
                notificationService.notifyAdmins(null, user.getId(),
                        "Password reset requested for " + user.getEmail() + ".");
            }
            dispatchPasswordResetEmailAfterCommit(user, code, false);
        });
        return new PasswordResetResponse(
                "If an active account exists for this email, a password reset code and link have been sent.");
    }

    @Override
    @Transactional(noRollbackFor = ApiException.class)
    public PasswordResetResponse confirmPasswordReset(ResetPasswordWithCodeRequest r) {
        if (!r.newPassword().equals(r.confirmPassword())) {
            throw ApiException.badRequest("New passwords do not match.");
        }
        String normalized = r.email().trim().toLowerCase(Locale.ROOT);
        User user = users.findByEmailIgnoreCase(normalized)
                .filter(User::isActive)
                .orElseThrow(() -> ApiException.badRequest("Invalid or expired password reset code."));

        if (passwordResetTokens == null) {
            throw ApiException.badRequest("Password reset is not available.");
        }

        PasswordResetToken token = passwordResetTokens
                .findTopByUserIdAndUsedAtIsNullOrderByCreatedAtDescIdDesc(user.getId())
                .orElseThrow(() -> ApiException.badRequest("Invalid or expired password reset code."));

        LocalDateTime now = LocalDateTime.now();
        if (token.isUsed() || token.isExpired(now) || token.getAttempts() >= MAX_RESET_ATTEMPTS) {
            token.setUsedAt(now);
            passwordResetTokens.save(token);
            throw ApiException.badRequest("Invalid or expired password reset code.");
        }

        String suppliedHash = sha256Hex(r.code().replaceAll("\\s+", ""));
        boolean matches = MessageDigest.isEqual(
                suppliedHash.getBytes(StandardCharsets.UTF_8),
                token.getTokenHash().getBytes(StandardCharsets.UTF_8));
        if (!matches) {
            int nextAttempts = token.getAttempts() + 1;
            token.setAttempts(nextAttempts);
            if (nextAttempts >= MAX_RESET_ATTEMPTS) {
                token.setUsedAt(now);
            }
            passwordResetTokens.save(token);
            throw ApiException.badRequest("Invalid or expired password reset code.");
        }

        user.setPasswordHash(encoder.encode(r.newPassword()));
        user.bumpSessionVersion();
        users.save(user);
        token.setUsedAt(now);
        passwordResetTokens.save(token);
        passwordResetTokens.invalidateActiveTokens(user.getId(), now);
        recordAudit(user, "PASSWORD_RESET_COMPLETED", user, "Password reset completed for " + user.getEmail());
        dispatchPasswordChangedEmailAfterCommit(user);
        return new PasswordResetResponse("Password has been reset successfully. You can now log in.");
    }

    @Override
    @Transactional
    public AdminSendPasswordResetResponse adminSendPasswordResetEmail(UserPrincipal actor, UUID id) {
        User admin = currentUser.load(actor);
        User target = find(id);
        if (!target.isActive()) {
            throw ApiException.badRequest("Cannot send a password reset email to an inactive account.");
        }
        String code = issueResetToken(target, true);
        boolean sent = emailService != null && emailService.sendPasswordResetEmail(
                target.getEmail(), target.getFullName(), code, passwordResetExpirationMinutes, true);
        recordAudit(admin, "PASSWORD_RESET_EMAIL_SENT_BY_ADMIN", target,
                "Admin sent password reset email to " + target.getEmail() + " (sent=" + sent + ")");
        String msg = sent
                ? "Password reset code sent to " + target.getEmail() + "."
                : "Password reset code generated, but SMTP mail is not enabled/configured.";
        return new AdminSendPasswordResetResponse(target.getPublicId(), target.getEmail(), sent, msg);
    }

    // ---------- helpers ----------

    private User createUser(String fullName, String email, String rawPassword, Role role, Job job, String phone) {
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        validateAllowedDomain(normalized);
        if (users.existsByEmailIgnoreCase(normalized)) {
            throw ApiException.conflict("An account with this email already exists.");
        }
        String cleanPhone = blankToNull(phone);
        PhoneValidator.validateOrThrow(cleanPhone);
        User u = new User();
        u.setFullName(fullName.trim());
        u.setEmail(normalized);
        u.setPasswordHash(encoder.encode(rawPassword));
        u.setRole(role);
        u.setJob(job == null ? Job.OTHER : job);
        u.setAccountStatus(AccountStatus.ACTIVE);
        u.setPhone(cleanPhone);
        User saved = users.save(u);
        recordAudit(saved, "USER_CREATED", saved, "Created account " + saved.getEmail() + " role=" + role.name()
                + " job=" + saved.getJob().name());
        return saved;
    }

    private static String deriveNameFromEmail(String email) {
        String local = email == null ? "User" : email.trim().split("@")[0];
        String cleaned = local.replace('.', ' ').replace('_', ' ').trim();
        if (cleaned.length() < 2) {
            return "BiT User";
        }
        return cleaned.length() > 100 ? cleaned.substring(0, 100) : cleaned;
    }

    private void validateAllowedDomain(String normalizedEmail) {
        if (allowedEmailDomains.isEmpty()) {
            return;
        }
        int at = normalizedEmail.lastIndexOf('@');
        String domain = at >= 0 ? normalizedEmail.substring(at + 1) : "";
        boolean allowed = allowedEmailDomains.stream()
                .anyMatch(d -> domain.equals(d) || domain.endsWith("." + d));
        if (!allowed) {
            String formatted = allowedEmailDomains.stream().map(d -> "@" + d).reduce((a, b) -> a + " or " + b).orElse("");
            throw ApiException.badRequest("Only BiT / Bahir Dar University email addresses (" + formatted + ") are allowed.");
        }
    }

    private User find(UUID id) {
        return users.findByPublicId(id).orElseThrow(() -> ApiException.notFound("User not found."));
    }

    private void requireAnotherActiveAdmin(User target) {
        if (target.isActive() && users.countByRoleAndAccountStatus(Role.ADMIN, AccountStatus.ACTIVE) <= 1) {
            throw ApiException.conflict("At least one active administrator is required.");
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private void recordAudit(User actor, String action, User target, String details) {
        if (auditLog != null) {
            auditLog.record(actor, action, "USER", target.getPublicId().toString(), details);
        }
    }

    private String issueResetToken(User user, boolean requestedByAdmin) {
        if (passwordResetTokens == null) {
            throw ApiException.badRequest("Password reset is not available.");
        }
        LocalDateTime now = LocalDateTime.now();
        passwordResetTokens.invalidateActiveTokens(user.getId(), now);
        String code = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
        PasswordResetToken token = new PasswordResetToken();
        token.setUser(user);
        token.setTokenHash(sha256Hex(code));
        token.setExpiresAt(now.plusMinutes(passwordResetExpirationMinutes));
        token.setRequestedByAdmin(requestedByAdmin);
        passwordResetTokens.saveAndFlush(token);
        return code;
    }

    private void dispatchPasswordResetEmailAfterCommit(User user, String code, boolean triggeredByAdmin) {
        if (emailService == null) {
            return;
        }
        runAfterCommit(() -> emailService.sendPasswordResetEmail(
                user.getEmail(), user.getFullName(), code, passwordResetExpirationMinutes, triggeredByAdmin));
    }

    private void dispatchPasswordChangedEmailAfterCommit(User user) {
        if (emailService == null || user == null) {
            return;
        }
        runAfterCommit(() -> emailService.sendPasswordChangedEmail(user.getEmail(), user.getFullName()));
    }

    private static void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm not available", ex);
        }
    }
}
