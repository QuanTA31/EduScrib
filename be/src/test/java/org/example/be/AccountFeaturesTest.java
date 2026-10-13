package org.example.be;

import org.example.be.dto.administration.AdminDtos.FeedbackResponse;
import org.example.be.dto.administration.AdminDtos.SubmitFeedbackRequest;
import org.example.be.dto.administration.AdminDtos.UpdateFeedbackRequest;
import org.example.be.entity.administration.AccountCleanupCase;
import org.example.be.entity.administration.UserFeedback;
import org.example.be.repository.administration.AccountCleanupCaseRepository;
import org.example.be.service.administration.AccountCleanupService;
import org.example.be.service.administration.FeedbackService;
import org.example.be.auth.dto.AuthDtos.AuthResponse;
import org.example.be.auth.dto.AuthDtos.GoogleLoginRequest;
import org.example.be.auth.dto.AuthDtos.LoginRequest;
import org.example.be.auth.entity.User;
import org.example.be.auth.entity.UserRole;
import org.example.be.auth.repository.UserRepository;
import org.example.be.auth.service.GoogleAuthService;
import org.example.be.auth.service.GoogleTokenVerifier;
import org.example.be.auth.service.GoogleTokenVerifier.GoogleIdentity;
import org.example.be.auth.service.PasswordResetService;
import org.example.be.auth.service.TwoFactorService;
import org.example.be.service.calendar.CalendarFeedService;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.exception.ApiException;
import org.example.be.auth.security.Totp;
import org.example.be.entity.finance.FeeModel;
import org.example.be.entity.notification.EmailDelivery;
import org.example.be.repository.notification.EmailDeliveryRepository;
import org.example.be.dto.subscription.SubscriptionDtos.PaymentRequestResponse;
import org.example.be.dto.subscription.SubscriptionDtos.PlanPriceRequest;
import org.example.be.service.subscription.SubscriptionBillingService;
import org.example.be.service.subscription.SubscriptionService;
import org.example.be.support.IntegrationTest;
import org.example.be.dto.user.StudentDtos.StudentResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 2FA, password reset, Google sign-in, inactive-account cleanup, profile merge, iCal feed, plan purchase. */
class AccountFeaturesTest extends IntegrationTest {

    @MockitoBean
    private GoogleTokenVerifier googleVerifier;
    @Autowired
    private TwoFactorService twoFactorService;
    @Autowired
    private PasswordResetService passwordResetService;
    @Autowired
    private GoogleAuthService googleAuthService;
    @Autowired
    private AccountCleanupService cleanupService;
    @Autowired
    private AccountCleanupCaseRepository cleanupCaseRepository;
    @Autowired
    private CalendarFeedService calendarFeedService;
    @Autowired
    private SubscriptionService subscriptionService;
    @Autowired
    private SubscriptionBillingService billingService;
    @Autowired
    private org.example.be.service.subscription.PlanQuotaService planQuotaService;
    @Autowired
    private org.example.be.service.administration.AdminService adminService;
    @Autowired
    private EmailDeliveryRepository emailRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private FeedbackService feedbackService;

    /** Admin 2FA: login needs the authenticator code, and each recovery code works only once. */
    @Test
    void adminTwoFactorNeedsTheAuthenticatorCodeAndRecoveryCodesWorkOnce() {
        Long adminId = jdbc.sql("select id from identity.users where role = 'ADMIN'").query(Long.class).single();
        String secret = twoFactorService.startSetup(adminId).secret();
        List<String> recovery = twoFactorService.enable(adminId, Totp.code(secret, Instant.now())).recoveryCodes();
        assertThat(recovery).hasSize(8);

        String email = jdbc.sql("select email from identity.users where id = ?").param(adminId).query(String.class).single();
        AuthResponse step1 = authService.login(new LoginRequest(email, "Admin@12345"), null).response();
        assertThat(step1.twoFactorRequired()).isTrue();
        assertThat(step1.accessToken()).isNull();

        assertThatThrownBy(() -> twoFactorService.completeLogin(step1.challengeToken(), "000000", null))
                .isInstanceOf(ApiException.class);
        String next = Totp.code(secret, Instant.now().plusSeconds(30)); // a newer step than the one used to enable
        assertThat(twoFactorService.completeLogin(step1.challengeToken(), next, null).response().accessToken()).isNotBlank();
        assertThat(twoFactorService.completeLogin(step1.challengeToken(), recovery.getFirst(), null).response().accessToken()).isNotBlank();
        assertThatThrownBy(() -> twoFactorService.completeLogin(step1.challengeToken(), recovery.getFirst(), null))
                .isInstanceOf(ApiException.class);
    }

    /** Forgot password emails a reset link that works a single time. */
    @Test
    void forgotPasswordEmailsASingleUseLink() {
        String email = "gv-" + UUID.randomUUID() + "@test.local";
        User user = authService.createUser(UserRole.TEACHER, email, null, "Password#123");
        authService.createTeacherProfile(user.getId(), "Giáo viên");
        passwordResetService.requestReset(email.toUpperCase());
        passwordResetService.requestReset("khong-ton-tai@test.local"); // silently ignored

        EmailDelivery mail = emailRepository.findAll().stream()
                .filter(e -> e.getRecipientEmail().equals(email) && e.getEmailTemplate().equals("PASSWORD_RESET"))
                .findFirst().orElseThrow();
        Matcher token = Pattern.compile("token=([A-Za-z0-9_-]+)").matcher(mail.getBodyHtml());
        assertThat(token.find()).isTrue();

        passwordResetService.resetPassword(token.group(1), "NewPassword#456");
        assertThat(authService.login(new LoginRequest(email, "NewPassword#456"), null).response().accessToken()).isNotBlank();
        assertThatThrownBy(() -> passwordResetService.resetPassword(token.group(1), "Another#789"))
                .isInstanceOf(ApiException.class);
    }

    /** Google sign-up asks for the role first; a new student must confirm the display name (onboarding). */
    @Test
    void googleSignUpAsksForRoleThenStudentMustConfirmDisplayName() {
        String email = "hv-" + UUID.randomUUID() + "@gmail.com";
        when(googleVerifier.verify(anyString())).thenReturn(Optional.of(new GoogleIdentity("sub-" + email, email, true, "Lan Google")));

        AuthResponse first = googleAuthService.signIn(new GoogleLoginRequest("token", null, null), null).response();
        assertThat(first.signUpRequired()).isTrue();
        assertThat(first.googleName()).isEqualTo("Lan Google");

        AuthResponse created = googleAuthService.signIn(new GoogleLoginRequest("token", UserRole.STUDENT, null), null).response();
        assertThat(created.user().role()).isEqualTo(UserRole.STUDENT);
        assertThat(created.user().needsDisplayName()).isTrue();
        assertThat(authService.completeOnboarding(created.user().id(), "Nguyễn Lan").needsDisplayName()).isFalse();

        // Next time the same Google account signs straight in
        AuthResponse again = googleAuthService.signIn(new GoogleLoginRequest("token", null, null), null).response();
        assertThat(again.user().id()).isEqualTo(created.user().id());
        assertThat(again.user().displayName()).isEqualTo("Nguyễn Lan");
    }

    /**
     * Inactive accounts get a warning, cannot be deleted before the waiting period, and signing in again keeps them.
     */
    @Test
    void inactiveAccountIsWarnedCannotBeDeletedEarlyAndSigningInKeepsIt() {
        Long[] student = createStudentAccount("Lâu không dùng");
        User user = userRepository.findById(student[0]).orElseThrow();
        user.setLastActivityAt(Instant.now().minus(400, ChronoUnit.DAYS));
        userRepository.flush();

        cleanupService.scan();
        AccountCleanupCase cleanupCase = cleanupCaseRepository.findFirstByUserIdAndCleanupStatusIn(student[0],
                EnumSet.of(AccountCleanupCase.Status.WARNED)).orElseThrow();
        assertThatThrownBy(() -> cleanupService.approve(null, cleanupCase.getId())).isInstanceOf(ApiException.class);

        authService.signIn(user, null);
        assertThat(cleanupCaseRepository.findById(cleanupCase.getId()).orElseThrow().getCleanupStatus())
                .isEqualTo(AccountCleanupCase.Status.KEPT);
    }

    /** A teacher merges an account-less duplicate profile into the student's real account. */
    @Test
    void teacherMergesAnAccountlessDuplicateIntoTheStudentsAccount() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classA = createClass(teacher, "Lớp A", FeeModel.MONTHLY, 1, LocalDate.now());
        ClassDetailResponse classB = createClass(teacher, "Lớp B", FeeModel.MONTHLY, 1, LocalDate.now());
        Long duplicate = createManagedStudent(teacher, "An (tự tạo)", classA.id());
        Long[] account = createStudentAccount("An");
        enrollAccount(teacher, account[1], classA.id());
        assertThatThrownBy(() -> teacherStudentService.mergeStudents(teacher, duplicate, account[1]))
                .isInstanceOf(ApiException.class); // both in class A

        Long[] other = createStudentAccount("Bình");
        enrollAccount(teacher, other[1], classB.id());
        StudentResponse merged = teacherStudentService.mergeStudents(teacher, duplicate, other[1]);
        assertThat(merged.classes()).hasSize(2);
        assertThat(teacherStudentService.listStudents(teacher)).extracting(StudentResponse::id).doesNotContain(duplicate);
        assertThatThrownBy(() -> teacherStudentService.mergeStudents(teacher, account[1], other[1]))
                .isInstanceOf(ApiException.class); // account profiles are never merged away
    }

    /** The secret iCal feed lists sessions until the link is revoked. */
    @Test
    void calendarFeedListsSessionsUntilTheLinkIsRevoked() {
        Long teacher = createTeacher("Giáo viên");
        createClass(teacher, "Lớp lịch", FeeModel.MONTHLY, 1, LocalDate.now());
        String url = calendarFeedService.rotate(teacher).url();
        String token = url.substring(url.lastIndexOf('/') + 1).replace(".ics", "");
        String ics = calendarFeedService.ics(token);
        assertThat(ics).startsWith("BEGIN:VCALENDAR").contains("BEGIN:VEVENT").contains("SUMMARY:Lớp lịch");
        calendarFeedService.revoke(teacher);
        assertThatThrownBy(() -> calendarFeedService.ics(token)).isInstanceOf(ApiException.class);
    }

    /** A confirmed plan payment activates the plan and a renewal starts after the paid period. */
    @Test
    void confirmedPaymentActivatesThePlanAndARenewalContinuesAfterThePaidPeriod() {
        Long adminId = jdbc.sql("select id from identity.users where role = 'ADMIN'").query(Long.class).single();
        boolean hasPrice = jdbc.sql("select count(*) from subscription.subscription_plan_prices p join subscription.subscription_plans s on s.id = p.plan_id where s.plan_code = 'STUDIO' and p.billing_cycle = 'MONTHLY'")
                .query(Long.class).single() > 0;
        if (!hasPrice) {
            subscriptionService.addPrice(adminId, "STUDIO", new PlanPriceRequest("MONTHLY", 399_000L, null));
        }
        Long teacher = createTeacher("Giáo viên");
        PaymentRequestResponse request = billingService.requestPlan(teacher, "STUDIO", "MONTHLY");
        assertThat(request.status()).isEqualTo("PENDING");
        assertThat(request.transferReference()).startsWith("ES");
        assertThatThrownBy(() -> billingService.requestPlan(teacher, "STUDIO", "MONTHLY")).isInstanceOf(ApiException.class);

        PaymentRequestResponse confirmed = billingService.confirm(adminId, request.id(), "FT123");
        assertThat(confirmed.status()).isEqualTo("CONFIRMED");
        assertThat(subscriptionService.teacherPlan(teacher).planCode()).isEqualTo("STUDIO");

        PaymentRequestResponse renewal = billingService.requestPlan(teacher, "STUDIO", "MONTHLY");
        assertThat(renewal.coveredPeriodStart()).isEqualTo(confirmed.coveredPeriodEnd());
    }

    /** Buys STUDIO for a teacher, adds a STUDIO-only feature and limit, and returns the teacher id. */
    private Long teacherWithPaidPlan() {
        Long adminId = jdbc.sql("select id from identity.users where role = 'ADMIN'").query(Long.class).single();
        boolean hasPrice = jdbc.sql("select count(*) from subscription.subscription_plan_prices p join subscription.subscription_plans s on s.id = p.plan_id where s.plan_code = 'STUDIO' and p.billing_cycle = 'MONTHLY'")
                .query(Long.class).single() > 0;
        if (!hasPrice) {
            subscriptionService.addPrice(adminId, "STUDIO", new PlanPriceRequest("MONTHLY", 399_000L, null));
        }
        jdbc.sql("insert into subscription.subscription_plan_features (plan_id, feature_code) select id, 'F1_TEST_FEATURE' from subscription.subscription_plans where plan_code = 'STUDIO' on conflict do nothing").update();
        jdbc.sql("delete from subscription.subscription_plan_limits where limit_code = 'MAX_OPEN_CLASSES' and plan_id in (select id from subscription.subscription_plans where plan_code in ('STUDIO', 'FREE'))").update();
        jdbc.sql("insert into subscription.subscription_plan_limits (plan_id, limit_code, limit_value) select id, 'MAX_OPEN_CLASSES', case when plan_code = 'FREE' then 3 else 500 end from subscription.subscription_plans where plan_code in ('STUDIO', 'FREE')").update();
        Long teacher = createTeacher("Giáo viên gói");
        PaymentRequestResponse request = billingService.requestPlan(teacher, "STUDIO", "MONTHLY");
        billingService.confirm(adminId, request.id(), "FT-F1");
        return teacher;
    }

    /** Pushes the teacher's paid period into the past without running the expiry job. */
    private void lapseSubscription(Long teacher) {
        jdbc.sql("update subscription.teacher_subscriptions set current_period_start = now() - interval '31 days', current_period_end = now() - interval '1 hour' where teacher_id = ?")
                .param(teacher).update();
    }

    /** A plan whose period has ended counts as the default plan at once, even before the job runs. */
    @Test
    void lapsedPaidPlanFallsBackToDefaultPlanBeforeTheJobRuns() {
        Long teacher = teacherWithPaidPlan();
        assertThat(subscriptionService.hasFeature(teacher, "F1_TEST_FEATURE")).isTrue();
        assertThat(subscriptionService.limitFor(teacher, "MAX_OPEN_CLASSES")).isEqualTo(500L);
        lapseSubscription(teacher);

        var plan = subscriptionService.teacherPlan(teacher);
        assertThat(plan.planCode()).isEqualTo("FREE");
        assertThat(plan.lapsedPlanName()).isNotNull();
        assertThat(plan.lapsedAt()).isNotNull();
        assertThat(subscriptionService.limitFor(teacher, "MAX_OPEN_CLASSES")).isEqualTo(3L);
        assertThat(subscriptionService.hasFeature(teacher, "F1_TEST_FEATURE")).isFalse();
        assertThat(planQuotaService.usage(teacher).planCode()).isEqualTo("FREE");
    }

    /** The admin overview and user list no longer show a lapsed teacher on the paid plan. */
    @Test
    void lapsedPaidPlanIsNotCountedInAdminViews() {
        Long teacher = teacherWithPaidPlan();
        long studioBefore = adminService.overview().subscribersByPlan().getOrDefault("STUDIO", 0L);
        lapseSubscription(teacher);
        long studioAfter = adminService.overview().subscribersByPlan().getOrDefault("STUDIO", 0L);
        assertThat(studioAfter).isEqualTo(studioBefore - 1);
        var users = adminService.users(UserRole.TEACHER, "Giáo viên gói", 0, 50);
        assertThat(users.content()).filteredOn(u -> u.id().equals(teacher)).singleElement()
                .extracting(u -> u.planCode()).isEqualTo("FREE");
    }

    /** The startup expiry marks the row EXPIRED, notifies the teacher and keeps the lapsed plan name. */
    @Test
    void expireOnStartupMarksLapsedSubscriptionExpiredAndNotifies() {
        Long teacher = teacherWithPaidPlan();
        lapseSubscription(teacher);
        billingService.expireOnStartup();
        String status = jdbc.sql("select subscription_status from subscription.teacher_subscriptions where teacher_id = ? order by id desc limit 1")
                .param(teacher).query(String.class).single();
        assertThat(status).isEqualTo("EXPIRED");
        long notifications = jdbc.sql("select count(*) from notification.notifications where user_id = ? and notification_type = 'SUBSCRIPTION_EXPIRED'")
                .param(teacher).query(Long.class).single();
        assertThat(notifications).isEqualTo(1L);
        var plan = subscriptionService.teacherPlan(teacher);
        assertThat(plan.planCode()).isEqualTo("FREE");
        assertThat(plan.lapsedPlanName()).isNotNull();
    }

    /** An active plan exposes the period end as an Instant equal to the DB value and no lapsed plan. */
    @Test
    void activePlanExposesPeriodEndAsInstantAndNoLapsedPlan() {
        Long teacher = teacherWithPaidPlan();
        var plan = subscriptionService.teacherPlan(teacher);
        Instant expected = jdbc.sql("select current_period_end from subscription.teacher_subscriptions where teacher_id = ? and subscription_status = 'ACTIVE'")
                .param(teacher).query(java.sql.Timestamp.class).single().toInstant();
        assertThat(plan.planCode()).isEqualTo("STUDIO");
        assertThat(plan.currentPeriodEnd()).isEqualTo(expected);
        assertThat(plan.lapsedPlanName()).isNull();
        assertThat(plan.lapsedAt()).isNull();
    }

    /** The admin's internal note stays on admin endpoints; the submitter sees status and replies only. */
    @Test
    void submitterDoesNotSeeTheAdminInternalNote() throws Exception {
        Long adminId = jdbc.sql("select id from identity.users where role = 'ADMIN'").query(Long.class).single();
        Long teacher = createTeacher("Cô Góp Ý");
        FeedbackResponse submitted = feedbackService.submit(teacher,
                new SubmitFeedbackRequest(UserFeedback.Type.BUG_REPORT, "Lỗi lịch", "Không lưu được lịch", null), "JUnit");
        feedbackService.update(submitted.id(), new UpdateFeedbackRequest(UserFeedback.Status.IN_REVIEW, "Ghi chú nội bộ"));
        feedbackService.reply(adminId, submitted.id(), "Đang kiểm tra");

        assertThat(feedbackService.search(null, null)).filteredOn(f -> f.id().equals(submitted.id()))
                .singleElement().extracting(FeedbackResponse::adminNote).isEqualTo("Ghi chú nội bộ");

        mockMvc.perform(get("/api/v1/feedback/mine").header("Authorization", bearer(teacher, UserRole.TEACHER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(submitted.id()))
                .andExpect(jsonPath("$[0].status").value("IN_REVIEW"))
                .andExpect(jsonPath("$[0].adminNote").doesNotExist())
                .andExpect(jsonPath("$[0].replies[0].fromAdmin").value(true));

        Long otherTeacher = createTeacher("Thầy Khác");
        mockMvc.perform(get("/api/v1/feedback/mine").header("Authorization", bearer(otherTeacher, UserRole.TEACHER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }
}
