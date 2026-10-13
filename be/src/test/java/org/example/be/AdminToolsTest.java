package org.example.be;

import org.example.be.dto.administration.AdminDtos.SubmitFeedbackRequest;
import org.example.be.entity.administration.UserFeedback;
import org.example.be.service.administration.AccountCleanupService;
import org.example.be.service.administration.AdminService;
import org.example.be.service.administration.DataDeletionRequestService;
import org.example.be.service.administration.FeedbackService;
import org.example.be.auth.entity.User;
import org.example.be.auth.entity.UserRole;
import org.example.be.auth.repository.UserRepository;
import org.example.be.service.audit.AuditLogService;
import org.example.be.exception.ApiException;
import org.example.be.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
    private FeedbackService feedbackService;
    @Autowired
    private DataDeletionRequestService deletionService;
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

    /** Number of audit rows with the given action name (all actors). */
    private long auditCount(String action) {
        return jdbc.sql("select count(*) from administration.audit_logs where action_name = ?").param(action)
                .query(Long.class).single();
    }

    /** Value of one expression (SQL text, test-only constant) on the newest audit row of the given action. */
    private String lastAudit(String action, String expression) {
        return jdbc.sql("select " + expression + " from administration.audit_logs where action_name = ? order by id desc limit 1")
                .param(action).query(String.class).single();
    }

    /** Changing a plan's limits writes one PLAN_LIMITS_CHANGED row; re-sending the same values writes nothing. */
    @Test
    void planLimitsChangeIsAuditedOnlyWhenValueChanges() throws Exception {
        Long admin = adminId();
        String token = bearer(admin, UserRole.ADMIN);
        long before = auditCount("PLAN_LIMITS_CHANGED");
        mockMvc.perform(put("/api/v1/admin/plans/BASIC/limits").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"MAX_ACTIVE_STUDENTS\":77}"))
                .andExpect(status().isOk());
        assertThat(auditCount("PLAN_LIMITS_CHANGED")).isEqualTo(before + 1);
        assertThat(lastAudit("PLAN_LIMITS_CHANGED", "actor_user_id::text")).isEqualTo(admin.toString());
        assertThat(lastAudit("PLAN_LIMITS_CHANGED", "entity_table")).isEqualTo("subscription_plans");
        assertThat(lastAudit("PLAN_LIMITS_CHANGED", "new_values->>'MAX_ACTIVE_STUDENTS'")).isEqualTo("77");
        assertThat(lastAudit("PLAN_LIMITS_CHANGED", "new_values->>'plan'")).isEqualTo("BASIC");

        mockMvc.perform(put("/api/v1/admin/plans/BASIC/limits").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"MAX_ACTIVE_STUDENTS\":77}"))
                .andExpect(status().isOk());
        assertThat(auditCount("PLAN_LIMITS_CHANGED")).isEqualTo(before + 1);
    }

    /** A limit cleared to unlimited (null) is stored as JSON null in the audit row, without an NPE. */
    @Test
    void planLimitSetToUnlimitedIsAuditedAsJsonNull() throws Exception {
        String token = bearer(adminId(), UserRole.ADMIN);
        mockMvc.perform(put("/api/v1/admin/plans/BASIC/limits").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"MAX_OPEN_CLASSES\":5}"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/v1/admin/plans/BASIC/limits").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"MAX_OPEN_CLASSES\":null}"))
                .andExpect(status().isOk());
        assertThat(lastAudit("PLAN_LIMITS_CHANGED", "jsonb_typeof(new_values->'MAX_OPEN_CLASSES')")).isEqualTo("null");
    }

    /** Replacing a plan's feature list writes PLAN_FEATURES_CHANGED with the new list. */
    @Test
    void planFeaturesChangeIsAudited() throws Exception {
        String token = bearer(adminId(), UserRole.ADMIN);
        mockMvc.perform(put("/api/v1/admin/plans/BASIC/features").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("[]"))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/v1/admin/plans/BASIC/features").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("[\"PAYMENT_REMINDER_EMAIL\"]"))
                .andExpect(status().isOk());
        assertThat(lastAudit("PLAN_FEATURES_CHANGED", "new_values->'features'")).isEqualTo("[\"PAYMENT_REMINDER_EMAIL\"]");
        assertThat(lastAudit("PLAN_FEATURES_CHANGED", "new_values->>'plan'")).isEqualTo("BASIC");
    }

    /** Adding a price writes PLAN_PRICE_SCHEDULED with the price, cycle and effective date. */
    @Test
    void planPriceScheduleIsAudited() throws Exception {
        String token = bearer(adminId(), UserRole.ADMIN);
        String effectiveFrom = LocalDate.now().plusDays(30).toString();
        mockMvc.perform(post("/api/v1/admin/plans/BASIC/prices").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"billingCycle\":\"MONTHLY\",\"priceAmount\":99000,\"effectiveFrom\":\"" + effectiveFrom + "\"}"))
                .andExpect(status().isOk());
        assertThat(lastAudit("PLAN_PRICE_SCHEDULED", "new_values->>'priceAmount'")).isEqualTo("99000");
        assertThat(lastAudit("PLAN_PRICE_SCHEDULED", "new_values->>'billingCycle'")).isEqualTo("MONTHLY");
        assertThat(lastAudit("PLAN_PRICE_SCHEDULED", "new_values->>'effectiveFrom'")).isNotNull();
        assertThat(lastAudit("PLAN_PRICE_SCHEDULED", "actor_user_id::text")).isEqualTo(adminId().toString());
    }

    /** Exporting the user list writes USERS_EXPORTED with the filters and row count, and returns the file. */
    @Test
    void userExportIsAuditedWithoutReadOnlyError() throws Exception {
        createTeacher("Cô Xuất Excel");
        mockMvc.perform(get("/api/v1/admin/users/export").header("Authorization", bearer(adminId(), UserRole.ADMIN))
                        .param("role", "TEACHER"))
                .andExpect(status().isOk());
        assertThat(lastAudit("USERS_EXPORTED", "new_values->>'role'")).isEqualTo("TEACHER");
        assertThat(Integer.parseInt(lastAudit("USERS_EXPORTED", "new_values->>'rowCount'"))).isGreaterThanOrEqualTo(1);
    }

    /** Running the cleanup scan from the admin screen writes CLEANUP_SCAN_RUN with the flagged and warned counts. */
    @Test
    void cleanupScanRunIsAudited() throws Exception {
        Long admin = adminId();
        mockMvc.perform(post("/api/v1/admin/cleanup-cases/scan").header("Authorization", bearer(admin, UserRole.ADMIN)))
                .andExpect(status().isOk());
        assertThat(lastAudit("CLEANUP_SCAN_RUN", "actor_user_id::text")).isEqualTo(admin.toString());
        assertThat(lastAudit("CLEANUP_SCAN_RUN", "(new_values->>'flagged') is not null")).isEqualTo("t");
        assertThat(lastAudit("CLEANUP_SCAN_RUN", "(new_values->>'warned') is not null")).isEqualTo("t");
    }

    /** Feedback update, reply and merge are audited, and the audit rows keep the note and reply text out. */
    @Test
    void feedbackActionsAreAuditedWithoutContent() throws Exception {
        Long admin = adminId();
        String token = bearer(admin, UserRole.ADMIN);
        Long teacher = createTeacher("Cô Góp Ý");
        Long feedback = feedbackService.submit(teacher, new SubmitFeedbackRequest(UserFeedback.Type.BUG_REPORT,
                "Lỗi báo cáo", "Nội dung góp ý chi tiết", null), "junit").id();
        Long original = feedbackService.submit(teacher, new SubmitFeedbackRequest(UserFeedback.Type.BUG_REPORT,
                "Lỗi gốc", "Nội dung gốc", null), "junit").id();

        mockMvc.perform(put("/api/v1/admin/feedback/{id}", feedback).header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"IN_REVIEW\",\"adminNote\":\"SĐT 0912345678\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/admin/feedback/{id}/replies", feedback).header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"content\":\"Đã nhận, sẽ sửa trong tuần này\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/admin/feedback/{id}/duplicate-of", feedback).header("Authorization", token)
                        .param("originalId", original.toString()))
                .andExpect(status().isOk());

        assertThat(lastAudit("FEEDBACK_UPDATED", "entity_id::text")).isEqualTo(feedback.toString());
        assertThat(lastAudit("FEEDBACK_REPLIED", "entity_id::text")).isEqualTo(feedback.toString());
        assertThat(lastAudit("FEEDBACK_MERGED", "new_values->>'duplicateOf'")).isEqualTo(original.toString());
        for (String action : List.of("FEEDBACK_UPDATED", "FEEDBACK_REPLIED", "FEEDBACK_MERGED")) {
            String text = lastAudit(action, "coalesce(old_values::text, '') || ' ' || coalesce(new_values::text, '')");
            assertThat(text).doesNotContain("0912345678", "Đã nhận", "Nội dung góp ý", "SĐT");
        }
        assertThat(lastAudit("FEEDBACK_UPDATED", "new_values->>'noteChanged'")).isEqualTo("true");
    }

    /** An admin changing their own password is audited as PASSWORD_CHANGED; a teacher changing theirs is not. */
    @Test
    void passwordChangeIsAuditedOnlyForAdmin() throws Exception {
        Long admin = adminId();
        jdbc.sql("update identity.users set must_change_password = true where id = ?").param(admin).update();
        mockMvc.perform(post("/api/v1/auth/change-password").header("Authorization", bearer(admin, UserRole.ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"newPassword\":\"AdminNew#2026\"}"))
                .andExpect(status().isOk());
        assertThat(lastAudit("PASSWORD_CHANGED", "actor_user_id::text")).isEqualTo(admin.toString());

        long before = auditCount("PASSWORD_CHANGED");
        Long teacher = createTeacher("Cô Đổi Mật Khẩu");
        mockMvc.perform(post("/api/v1/auth/change-password").header("Authorization", bearer(teacher, UserRole.TEACHER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"Password#123\",\"newPassword\":\"Teacher#New2026\"}"))
                .andExpect(status().isOk());
        assertThat(auditCount("PASSWORD_CHANGED")).isEqualTo(before);
    }

    /** Unlinking Google writes only the masked email to the audit row. */
    @Test
    void unlinkGoogleAuditsMaskedEmail() {
        Long admin = adminId();
        Long teacher = createTeacher("Cô Gỡ Google");
        jdbc.sql("""
                        insert into identity.user_external_identities (user_id, provider, provider_subject, provider_email)
                        values (?, 'GOOGLE', ?, 'su.co@gmail.com')
                        """).params(teacher, "sub-mask-" + teacher).update();
        adminService.unlinkGoogle(admin, teacher);
        assertThat(lastAudit("USER_GOOGLE_UNLINKED", "old_values->>'googleEmail'")).isEqualTo("s***@gmail.com");
        assertThat(lastAudit("USER_GOOGLE_UNLINKED", "coalesce(old_values::text, '')")).doesNotContain("su.co@");
    }

    /** Rejecting a deletion request writes no note into the audit row (new_values is an empty object). */
    @Test
    void deletionRejectAuditHasNoNote() {
        Long admin = adminId();
        Long teacher = createTeacher("Cô Xoá Dữ Liệu");
        Long requestId = deletionService.submit(teacher, "Không dùng nữa").id();
        deletionService.start(admin, requestId);
        deletionService.reject(admin, requestId, "Lý do có SĐT 0912345678");
        assertThat(lastAudit("DELETION_REQUEST_REJECTED", "new_values::text")).isEqualTo("{}");
        assertThat(lastAudit("DELETION_REQUEST_REJECTED", "coalesce(old_values::text, '')")).doesNotContain("0912345678");
    }

    /** The admin audit list shows the admin's actions with the actor named "Quản trị viên". */
    @Test
    void adminAuditListShowsAdminActor() throws Exception {
        String token = bearer(adminId(), UserRole.ADMIN);
        mockMvc.perform(put("/api/v1/admin/plans/BASIC/limits").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"MAX_ACTIVE_STUDENTS\":78}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/admin/audit-logs").header("Authorization", token).param("action", "PLAN_LIMITS_CHANGED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].actorName").value("Quản trị viên"))
                .andExpect(jsonPath("$.content[0].newValues.MAX_ACTIVE_STUDENTS").value(78));
    }

    /** Missing request parameters return a Vietnamese 400 without the stack trace. */
    @Test
    void missingParameterReturnsVietnamese400() throws Exception {
        String token = bearer(createTeacher("Cô Tham Số"), UserRole.TEACHER);
        mockMvc.perform(get("/api/v1/teacher/monthly-reports").header("Authorization", token).param("month", "2026-09-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Thiếu tham số: classId"))
                .andExpect(jsonPath("$.trace").doesNotExist());
    }

    /** A parameter of the wrong type returns a Vietnamese 400. */
    @Test
    void wrongParameterTypeReturnsVietnamese400() throws Exception {
        String token = bearer(createTeacher("Cô Kiểu Sai"), UserRole.TEACHER);
        mockMvc.perform(get("/api/v1/teacher/monthly-reports").header("Authorization", token)
                        .param("classId", "abc").param("month", "2026-09-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Tham số không hợp lệ: classId"));
    }

    /** A malformed JSON body returns a Vietnamese 400 without the parser message. */
    @Test
    void malformedJsonReturnsVietnamese400() throws Exception {
        String token = bearer(createTeacher("Cô JSON Hỏng"), UserRole.TEACHER);
        mockMvc.perform(post("/api/v1/teacher/classes").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Dữ liệu gửi lên không đúng định dạng"))
                .andExpect(jsonPath("$.trace").doesNotExist());
    }

    /** A teacher cannot call admin-only plan, export or feedback endpoints, and nothing is audited. */
    @Test
    void teacherCannotCallAdminWriteEndpoints() throws Exception {
        String teacherToken = bearer(createTeacher("Cô Không Quyền"), UserRole.TEACHER);
        long limitsBefore = auditCount("PLAN_LIMITS_CHANGED");
        long exportBefore = auditCount("USERS_EXPORTED");
        mockMvc.perform(put("/api/v1/admin/plans/BASIC/limits").header("Authorization", teacherToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"MAX_ACTIVE_STUDENTS\":99}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/users/export").header("Authorization", teacherToken))
                .andExpect(status().isForbidden());
        assertThat(auditCount("PLAN_LIMITS_CHANGED")).isEqualTo(limitsBefore);
        assertThat(auditCount("USERS_EXPORTED")).isEqualTo(exportBefore);
    }
}
