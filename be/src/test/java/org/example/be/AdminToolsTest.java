package org.example.be;

import org.example.be.service.administration.AccountCleanupService;
import org.example.be.service.administration.AdminService;
import org.example.be.auth.entity.User;
import org.example.be.auth.entity.UserRole;
import org.example.be.auth.repository.UserRepository;
import org.example.be.service.audit.AuditLogService;
import org.example.be.exception.ApiException;
import org.example.be.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Admin troubleshooting actions, system statistics, cleanup dry run and the audit-log views (Module Z / A). */
class AdminToolsTest extends IntegrationTest {

    @Autowired
    private AdminService adminService;
    @Autowired
    private AccountCleanupService cleanupService;
    @Autowired
    private AuditLogService auditLogService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private JdbcClient jdbc;

    /** Id of the single admin account. */
    private Long adminId() {
        return jdbc.sql("select id from identity.users where role = 'ADMIN'").query(Long.class).single();
    }

    /** Force password change, revoke sessions and unlink Google work on users, never on the admin, and are audited. */
    @Test
    void adminTroubleshootingActions() throws Exception {
        Long admin = adminId();
        Long teacher = createTeacher("Cô Sự Cố");
        jdbc.sql("""
                        insert into identity.user_external_identities (user_id, provider, provider_subject, provider_email)
                        values (?, 'GOOGLE', ?, 'su.co@gmail.com')
                        """).params(teacher, "sub-" + teacher).update();

        adminService.forcePasswordChange(admin, teacher);
        assertThat(userRepository.findById(teacher).map(User::isMustChangePassword)).contains(true);
        assertThat(adminService.revokeSessions(admin, teacher)).isZero();
        adminService.unlinkGoogle(admin, teacher);
        assertThat(jdbc.sql("select count(*) from identity.user_external_identities where user_id = ?").param(teacher)
                .query(Long.class).single()).isZero();
        assertThatThrownBy(() -> adminService.unlinkGoogle(admin, teacher)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> adminService.forcePasswordChange(admin, admin)).isInstanceOf(ApiException.class);

        String token = bearer(admin, UserRole.ADMIN);
        mockMvc.perform(get("/api/v1/admin/users/{id}", teacher).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andExpect(jsonPath("$.googleEmail").doesNotExist());
        mockMvc.perform(get("/api/v1/admin/audit-logs").header("Authorization", token).param("action", "USER_GOOGLE_UNLINKED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].targetName").value("Cô Sự Cố"));
        mockMvc.perform(get("/api/v1/admin/system-stats").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailsLast30Days.length()").value(30));

        // Teachers cannot reach admin tools
        String teacherToken = bearer(teacher, UserRole.TEACHER);
        mockMvc.perform(get("/api/v1/admin/users/{id}", teacher).header("Authorization", teacherToken)).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/admin/users/{id}/revoke-sessions", teacher).header("Authorization", teacherToken))
                .andExpect(status().isForbidden());
    }

    /** The dry run reports without creating or changing cleanup cases. */
    @Test
    void cleanupPreviewChangesNothing() {
        long before = jdbc.sql("select count(*) from administration.account_cleanup_cases").query(Long.class).single();
        cleanupService.preview();
        assertThat(jdbc.sql("select count(*) from administration.account_cleanup_cases").query(Long.class).single()).isEqualTo(before);
    }

    /** A teacher's change history never shows another teacher's rows, and admin-only actions stay out of it. */
    @Test
    void teacherAuditLogIsTenantIsolated() throws Exception {
        Long teacherA = createTeacher("Cô A");
        Long teacherB = createTeacher("Thầy B");
        auditLogService.record(teacherA, teacherA, "ATTENDANCE_UPDATED", "session_attendances", -1L,
                Map.of("status", "ABSENT_UNEXCUSED"), Map.of("status", "PRESENT"));
        auditLogService.record(adminId(), null, "USER_LOCKED", "users", teacherA, null, Map.of());

        mockMvc.perform(get("/api/v1/teacher/audit-logs").header("Authorization", bearer(teacherA, UserRole.TEACHER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].category").value("ATTENDANCE"))
                .andExpect(jsonPath("$.content[0].newValues.status").value("PRESENT"));
        mockMvc.perform(get("/api/v1/teacher/audit-logs").header("Authorization", bearer(teacherB, UserRole.TEACHER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));
        mockMvc.perform(get("/api/v1/teacher/audit-logs").header("Authorization", bearer(teacherA, UserRole.TEACHER))
                        .param("category", "GRADE"))
                .andExpect(jsonPath("$.totalElements").value(0));
    }
}
