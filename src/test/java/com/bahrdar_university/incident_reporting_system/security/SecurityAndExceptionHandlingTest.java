package com.bahrdar_university.incident_reporting_system.security;

import com.bahrdar_university.incident_reporting_system.business.controller.AdminUserController;
import com.bahrdar_university.incident_reporting_system.business.controller.CategoryController;
import com.bahrdar_university.incident_reporting_system.business.controller.IncidentController;
import com.bahrdar_university.incident_reporting_system.business.dto.IncidentDtos.AnonymousReportResponse;
import com.bahrdar_university.incident_reporting_system.business.dto.PageResponse;
import com.bahrdar_university.incident_reporting_system.business.dto.UserDtos.UserDto;
import com.bahrdar_university.incident_reporting_system.business.enums.AccountStatus;
import com.bahrdar_university.incident_reporting_system.business.enums.Job;
import com.bahrdar_university.incident_reporting_system.business.enums.Role;
import com.bahrdar_university.incident_reporting_system.business.entity.User;
import com.bahrdar_university.incident_reporting_system.business.exception.GlobalExceptionHandler;
import com.bahrdar_university.incident_reporting_system.business.repository.UserRepository;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.ICategoryService;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.IIncidentService;
import com.bahrdar_university.incident_reporting_system.business.service.interfaces.IUserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {AdminUserController.class, AuthController.class, CategoryController.class, IncidentController.class})
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
class SecurityAndExceptionHandlingTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserRepository userRepository;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @MockitoBean
    private IUserService userService;

    @MockitoBean
    private ICategoryService categoryService;

    @MockitoBean
    private IIncidentService incidentService;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private static User buildUser(Long id, Role role, AccountStatus status, long sessionVersion) {
        User u = new User();
        u.setId(id);
        u.setEmail(role.name().toLowerCase() + "@bahrdar.edu.et");
        u.setFullName(role.name());
        u.setPasswordHash("hashed");
        u.setRole(role);
        u.setAccountStatus(status);
        u.setSessionVersion(sessionVersion);
        return u;
    }

    @Test
    void csrfEndpointIsPublicAndFormLoginReturnsRoleJson() throws Exception {
        mockMvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isNoContent());

        User reporter = buildUser(10L, Role.USER, AccountStatus.ACTIVE, 0L);
        reporter.setPasswordHash(passwordEncoder.encode("Pass@123"));
        when(userDetailsService.loadUserByUsername("student@bahrdar.edu.et"))
                .thenReturn(new UserPrincipal(reporter));

        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", "student@bahrdar.edu.et")
                        .param("password", "Pass@123"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(jsonPath("$.role").value("USER"));
    }

    @Test
    void anyoneCanSelfRegisterAsUserAndOnlyAdminCanCreateOfficers() throws Exception {
        String payload = """
                {"job":"LECTURER","email":"bit.lecturer@bahrdar.edu.et","password":"Password1"}
                """;
        when(userService.register(any())).thenReturn(new UserDto(
                UUID.randomUUID(), "bit lecturer", "bit.lecturer@bahrdar.edu.et",
                Role.USER, "User", Job.LECTURER, "Lecturer", AccountStatus.ACTIVE, null, null));

        // Unauthenticated public self-registration is allowed -> 201
        mockMvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.job").value("LECTURER"));

        // Unauthenticated forgot-password & reset-password endpoints are publicly accessible -> 200
        when(userService.requestPasswordReset(any())).thenReturn(
                new com.bahrdar_university.incident_reporting_system.business.dto.UserDtos.PasswordResetResponse("Sent"));
        mockMvc.perform(post("/api/auth/forgot-password")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"student@gmail.com\"}"))
                .andExpect(status().isOk());

        when(userService.confirmPasswordReset(any())).thenReturn(
                new com.bahrdar_university.incident_reporting_system.business.dto.UserDtos.PasswordResetResponse("Reset"));
        mockMvc.perform(post("/api/auth/reset-password")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"student@gmail.com\",\"code\":\"123456\",\"newPassword\":\"NewPass1\",\"confirmPassword\":\"NewPass1\"}"))
                .andExpect(status().isOk());

        // Officer and USER cannot create staff/officers via /api/admin/users -> 403
        User officer = buildUser(3L, Role.OFFICER, AccountStatus.ACTIVE, 0L);
        when(userRepository.findById(3L)).thenReturn(Optional.of(officer));

        mockMvc.perform(post("/api/admin/users")
                        .with(user(new UserPrincipal(officer)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Other\",\"email\":\"o@b.et\",\"password\":\"Password1\",\"role\":\"OFFICER\"}"))
                .andExpect(status().isForbidden());

        User reporter = buildUser(10L, Role.USER, AccountStatus.ACTIVE, 0L);
        when(userRepository.findById(10L)).thenReturn(Optional.of(reporter));

        mockMvc.perform(post("/api/admin/users")
                        .with(user(new UserPrincipal(reporter)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Other\",\"email\":\"o@b.et\",\"password\":\"Password1\",\"role\":\"OFFICER\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void unauthenticatedRequestReturns401Json() throws Exception {
        mockMvc.perform(get("/api/admin/users"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void userIsForbiddenFromAdminEndpoints() throws Exception {
        User reporter = buildUser(10L, Role.USER, AccountStatus.ACTIVE, 0L);
        when(userRepository.findById(10L)).thenReturn(Optional.of(reporter));

        mockMvc.perform(get("/api/admin/users")
                        .with(user(new UserPrincipal(reporter))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        mockMvc.perform(post("/api/admin/categories")
                        .with(user(new UserPrincipal(reporter)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Test\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanAccessAdminUsersEndpoint() throws Exception {
        User admin = buildUser(1L, Role.ADMIN, AccountStatus.ACTIVE, 0L);
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));
        when(userService.search(any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(new PageResponse<>(List.of(), 0, 10, 0, 0));

        mockMvc.perform(get("/api/admin/users")
                        .with(user(new UserPrincipal(admin))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray());
    }

    @Test
    void staleSessionVersionAfterPasswordResetReturns401() throws Exception {
        User principalUser = buildUser(2L, Role.OFFICER, AccountStatus.ACTIVE, 0L);
        User dbUserWithNewVersion = buildUser(2L, Role.OFFICER, AccountStatus.ACTIVE, 1L);
        when(userRepository.findById(2L)).thenReturn(Optional.of(dbUserWithNewVersion));

        mockMvc.perform(get("/api/incidents")
                        .with(user(new UserPrincipal(principalUser))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void exceptionHandlerMapsClientAndConcurrencyErrorsProperly() throws Exception {
        User admin = buildUser(1L, Role.ADMIN, AccountStatus.ACTIVE, 0L);
        when(userRepository.findById(1L)).thenReturn(Optional.of(admin));

        // Malformed JSON -> 400
        mockMvc.perform(post("/api/admin/categories")
                        .with(user(new UserPrincipal(admin)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{bad-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        // Wrong parameter type -> 400
        mockMvc.perform(get("/api/admin/users/not-a-number")
                        .with(user(new UserPrincipal(admin))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        // Unsupported HTTP method -> 405
        mockMvc.perform(delete("/api/admin/users")
                        .with(user(new UserPrincipal(admin)))
                        .with(csrf()))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.status").value(405));

        // Optimistic lock -> 409
        when(incidentService.changeStatus(any(), any(), any()))
                .thenThrow(new ObjectOptimisticLockingFailureException("Incident", 1L));
        mockMvc.perform(post("/api/incidents/" + UUID.randomUUID() + "/status")
                        .with(user(new UserPrincipal(admin)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"UNDER_REVIEW\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void repeatedFailedLoginsTriggerRateLimit429() throws Exception {
        User reporter = buildUser(99L, Role.USER, AccountStatus.ACTIVE, 0L);
        reporter.setEmail("ratelimit@bdu.edu.et");
        reporter.setPasswordHash(passwordEncoder.encode("Correct1"));
        when(userDetailsService.loadUserByUsername("ratelimit@bdu.edu.et"))
                .thenReturn(new UserPrincipal(reporter));

        for (int i = 0; i < 4; i++) {
            mockMvc.perform(post("/api/auth/login")
                            .with(csrf())
                            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                            .param("email", "ratelimit@bdu.edu.et")
                            .param("password", "WrongPass1"))
                    .andExpect(status().isUnauthorized());
        }

        // 5th failure hits the configured max attempts (5) and returns 429
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", "ratelimit@bdu.edu.et")
                        .param("password", "WrongPass1"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status").value(429));

        // Subsequent attempts remain blocked even with the right password until window expires
        mockMvc.perform(post("/api/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("email", "ratelimit@bdu.edu.et")
                        .param("password", "Correct1"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status").value(429));
    }

    @Test
    void anonymousIncidentEndpointAndPhoneValidationWorkProperly() throws Exception {
        when(categoryService.list(false)).thenReturn(List.of());
        mockMvc.perform(get("/api/categories"))
                .andExpect(status().isOk());

        when(incidentService.createAnonymous(any(), any())).thenReturn(new AnonymousReportResponse(
                UUID.randomUUID(), "INC-000200", "Facility damage", "Main Library",
                java.time.LocalDateTime.now(), "SUBMITTED", "Submitted", false, true, java.time.LocalDateTime.now()));
        mockMvc.perform(multipart("/api/incidents/anonymous")
                        .param("categoryId", "1")
                        .param("location", "Main Library")
                        .param("incidentDatetime", "2026-12-15T10:00")
                        .param("description", "Broken window near reading room")
                        .with(csrf()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reference").value("INC-000200"))
                .andExpect(jsonPath("$.anonymous").value(true));

        // Authenticated incident endpoint still rejects unauthenticated callers
        mockMvc.perform(multipart("/api/incidents")
                        .param("categoryId", "1")
                        .param("location", "Main Library")
                        .param("incidentDatetime", "2026-12-15T10:00")
                        .param("description", "Broken window near reading room")
                        .with(csrf()))
                .andExpect(status().isUnauthorized());

        // Phone numbers over 12 digits are rejected with 400 validation error
        mockMvc.perform(post("/api/auth/register")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"job\":\"STUDENT\",\"email\":\"longphone@bdu.edu.et\",\"password\":\"Password1\",\"phone\":\"1234567890123\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.phone").value("Phone number must not exceed 12 digits."));
    }
}
