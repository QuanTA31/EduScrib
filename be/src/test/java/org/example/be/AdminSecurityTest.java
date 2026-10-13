package org.example.be;

import org.example.be.auth.entity.UserRole;
import org.example.be.auth.security.Totp;
import org.example.be.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Instant;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Mandatory admin two-factor setup (flag on): restricted token, enabling, no disable, other roles unaffected. */
@TestPropertySource(properties = "eduscrib.admin.require-two-factor=true")
class AdminSecurityTest extends IntegrationTest {

    @Autowired
    private JdbcClient jdbc;

    private Long adminId;
    private String adminEmail;

    /** Clears the initial password change so that only the 2FA restriction is under test. */
    @BeforeEach
    void setUp() {
        adminId = jdbc.sql("select id from identity.users where role = 'ADMIN'").query(Long.class).single();
        adminEmail = jdbc.sql("select email from identity.users where id = ?").param(adminId).query(String.class).single();
        jdbc.sql("update identity.users set must_change_password = false where id = ?").param(adminId).update();
    }

    /** Logs the admin in over HTTP and returns the full response body JSON. */
    private MvcResult login() throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"identifier\":\"" + adminEmail + "\",\"password\":\"Admin@12345\"}"))
                .andExpect(status().isOk()).andReturn();
    }

    /** Extracts a top-level string field from a JSON body. */
    private String field(MvcResult result, String name) throws Exception {
        return com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$." + name);
    }

    /** Extracts a top-level string field from a JSON response ignoring null (returns null). */
    private String bearerFrom(MvcResult result) throws Exception {
        return "Bearer " + field(result, "accessToken");
    }

    /** Admin without 2FA gets a restricted token: admin endpoints answer 403 TWO_FACTOR_SETUP_REQUIRED. */
    @Test
    void adminWithoutTwoFactorIsBlockedFromAdminEndpoints() throws Exception {
        String token = bearerFrom(login());
        mockMvc.perform(get("/api/v1/admin/overview").header("Authorization", token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TWO_FACTOR_SETUP_REQUIRED"))
                .andExpect(jsonPath("$.detail").isNotEmpty());
    }

    /** The restricted token can still read /me (flag visible) and start the 2FA setup. */
    @Test
    void restrictedTokenCanReadMeAndStartSetup() throws Exception {
        String token = bearerFrom(login());
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.twoFactorMandatory").value(true))
                .andExpect(jsonPath("$.twoFactorEnabled").value(false));
        mockMvc.perform(post("/api/v1/auth/2fa/setup").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.secret").isNotEmpty());
    }

    /** After enabling 2FA the next login (password + code) yields a token that reaches admin endpoints; disable is refused. */
    @Test
    void enablingTwoFactorLiftsRestrictionAndItCannotBeDisabled() throws Exception {
        String token = bearerFrom(login());
        MvcResult setup = mockMvc.perform(post("/api/v1/auth/2fa/setup").header("Authorization", token))
                .andExpect(status().isOk()).andReturn();
        String secret = field(setup, "secret");
        mockMvc.perform(post("/api/v1/auth/2fa/enable").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + Totp.code(secret, Instant.now()) + "\"}"))
                .andExpect(status().isOk());

        MvcResult step1 = login();
        String challenge = field(step1, "challengeToken");
        MvcResult step2 = mockMvc.perform(post("/api/v1/auth/2fa/verify").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"challengeToken\":\"" + challenge + "\",\"code\":\""
                                + Totp.code(secret, Instant.now().plusSeconds(30)) + "\"}"))
                .andExpect(status().isOk()).andReturn();
        String full = bearerFrom(step2);
        mockMvc.perform(get("/api/v1/admin/overview").header("Authorization", full)).andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/2fa/disable").header("Authorization", full)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"" + Totp.code(secret, Instant.now().plusSeconds(60)) + "\"}"))
                .andExpect(status().isBadRequest());
    }

    /** The flag only applies to the admin: teachers and students still reach their own areas. */
    @Test
    void teacherAndStudentAreNotAffected() throws Exception {
        Long teacher = createTeacher("Giáo viên cờ 2FA");
        Long[] student = createStudentAccount("Học viên cờ 2FA");
        mockMvc.perform(get("/api/v1/teacher/classes").header("Authorization", bearer(teacher, UserRole.TEACHER)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/student/overview").header("Authorization", bearer(student[0], UserRole.STUDENT)))
                .andExpect(status().isOk());
    }

    /** Role checks: teacher/student get 403 on admin endpoints, no token gets 401; test helper token is not restricted. */
    @Test
    void adminEndpointsRespectRolesAndHelperTokenIsUnrestricted() throws Exception {
        Long teacher = createTeacher("Giáo viên thường");
        Long[] student = createStudentAccount("Học viên thường");
        mockMvc.perform(get("/api/v1/admin/overview").header("Authorization", bearer(teacher, UserRole.TEACHER)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/overview").header("Authorization", bearer(student[0], UserRole.STUDENT)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/overview")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/admin/overview").header("Authorization", bearer(adminId, UserRole.ADMIN)))
                .andExpect(status().isOk());
    }
}
