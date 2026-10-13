package org.example.be;

import jakarta.persistence.EntityManager;
import org.example.be.auth.entity.UserRole;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.dto.material.MaterialDtos.MaterialResponse;
import org.example.be.dto.material.MaterialDtos.ShareRequest;
import org.example.be.dto.portfolio.PortfolioDtos.ConvertLeadRequest;
import org.example.be.dto.reporting.ReportingDtos.TemplateResponse;
import org.example.be.dto.subscription.SubscriptionDtos.PaymentRequestResponse;
import org.example.be.dto.subscription.SubscriptionDtos.PlanPriceRequest;
import org.example.be.dto.subscription.SubscriptionDtos.StorageAddonRequest;
import org.example.be.dto.subscription.SubscriptionDtos.TeacherStorageAddonResponse;
import org.example.be.dto.subscription.SubscriptionDtos.UsageResponse;
import org.example.be.dto.user.StudentDtos.CreateStudentRequest;
import org.example.be.dto.user.StudentDtos.EnrollRequest;
import org.example.be.dto.user.StudentDtos.ReviewJoinRequest;
import org.example.be.dto.user.StudentDtos.UpdateStudentRequest;
import org.example.be.entity.classroom.ClassStatus;
import org.example.be.entity.finance.FeeModel;
import org.example.be.entity.portfolio.EnrollmentLead;
import org.example.be.entity.reporting.ReportTemplate;
import org.example.be.entity.storage.StoredFile;
import org.example.be.entity.user.TeacherStudentStatus;
import org.example.be.exception.ApiException;
import org.example.be.repository.classroom.ClassJoinCodeRepository;
import org.example.be.repository.portfolio.EnrollmentLeadRepository;
import org.example.be.service.material.MaterialService;
import org.example.be.service.portal.StudentPortalService;
import org.example.be.service.portfolio.PortfolioService;
import org.example.be.service.portfolio.TeacherPageService;
import org.example.be.service.reporting.ReportTemplateService;
import org.example.be.service.storage.StorageService;
import org.example.be.service.subscription.PlanQuotaService;
import org.example.be.service.subscription.StorageAddonService;
import org.example.be.service.subscription.SubscriptionBillingService;
import org.example.be.service.subscription.SubscriptionService;
import org.example.be.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Plan quotas: student/class/storage limits on every path, storage add-ons, over-limit behaviour, tenant isolation. */
class PlanQuotaTest extends IntegrationTest {

    private static final String ADDON = "PLUS_TEST";
    private static final long MB = 1_048_576L;

    @Autowired
    private SubscriptionService subscriptionService;
    @Autowired
    private SubscriptionBillingService billingService;
    @Autowired
    private PlanQuotaService quotaService;
    @Autowired
    private StorageAddonService addonService;
    @Autowired
    private MaterialService materialService;
    @Autowired
    private ReportTemplateService reportTemplateService;
    @Autowired
    private TeacherPageService teacherPageService;
    @Autowired
    private StorageService storageService;
    @Autowired
    private StudentPortalService portalService;
    @Autowired
    private PortfolioService portfolioService;
    @Autowired
    private ClassJoinCodeRepository joinCodeRepository;
    @Autowired
    private EnrollmentLeadRepository leadRepository;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private JdbcClient jdbc;

    private Long adminId;

    /** Resolves the admin id and starts every test with FREE limits unlimited except a 100 MB storage cap (tests then set what they need). */
    @BeforeEach
    void setUp() {
        adminId = jdbc.sql("select id from identity.users where role = 'ADMIN'").query(Long.class).single();
        limits(null, null, 100 * MB);
    }

    // ---------- helpers ----------

    /** Sets the FREE plan limits (null = unlimited). */
    private void limits(Long students, Long classes, Long storage) {
        Map<String, Long> map = new HashMap<>();
        map.put("MAX_ACTIVE_STUDENTS", students);
        map.put("MAX_OPEN_CLASSES", classes);
        map.put("MAX_STORAGE_BYTES", storage);
        subscriptionService.updateLimits("FREE", map);
    }

    /** Creates the test add-on (extraBytes, monthly 10.000, yearly 100.000). */
    private void createAddon(long extraBytes) {
        addonService.create(adminId, new StorageAddonRequest(ADDON, "Thêm test", extraBytes, 10_000L, 100_000L, null, null));
    }

    /** Creates a managed student without a class. */
    private Long newStudent(Long teacher, String name) {
        return teacherStudentService.createStudent(teacher, new CreateStudentRequest(name, null, null, null, true, null)).id();
    }

    /** Changes the teacher-student relationship status. */
    private void setRelationship(Long teacher, Long studentId, TeacherStudentStatus status) {
        teacherStudentService.updateStudent(teacher, studentId,
                new UpdateStudentRequest(null, null, null, status, false, null, null, null, null));
    }

    /** Current relationship status of a student for a teacher. */
    private TeacherStudentStatus relationship(Long teacher, Long studentId) {
        entityManager.flush();
        entityManager.clear();
        return teacherStudentRepository.findByTeacherIdAndStudentId(teacher, studentId).orElseThrow().getRelationshipStatus();
    }

    /** Count of ACTIVE student relations. */
    private long activeStudents(Long teacher) {
        entityManager.flush();
        return jdbc.sql("select count(*) from profile.teacher_students where teacher_id = ? and relationship_status = 'ACTIVE'")
                .param(teacher).query(Long.class).single();
    }

    /** Date of a past Monday for class start. */
    private LocalDate start() {
        return LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(2);
    }

    /** Creates a class for the teacher. */
    private ClassDetailResponse newClass(Long teacher, String name) {
        return createClass(teacher, name, FeeModel.PER_SESSION, 100_000, start());
    }

    /** Asserts a 400 ApiException whose message starts with the prefix. */
    private static void assertBadRequest(Runnable action, String prefix) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.getStatus().value()).isEqualTo(400);
            assertThat(e.getMessage()).startsWith(prefix);
        });
    }

    /** Cached storage_used_bytes of a teacher. */
    private long cachedUsed(Long teacher) {
        entityManager.flush();
        return jdbc.sql("select storage_used_bytes from profile.teacher_profiles where user_id = ?").param(teacher)
                .query(Long.class).single();
    }

    /** Uploads a material of the given size. */
    private MaterialResponse uploadMaterial(Long teacher, int size) {
        return materialService.upload(teacher, null, "Tài liệu", null, "t.pdf", "application/pdf", new byte[size]);
    }

    /** Number of in-app notifications of a type. */
    private long notifications(Long user, String type) {
        entityManager.flush();
        return jdbc.sql("select count(*) from notification.in_app_notifications where recipient_user_id = ? and notification_type = ?")
                .params(user, type).query(Long.class).single();
    }

    /** Makes sure STUDIO has a monthly price. */
    private void ensureStudioPrice() {
        boolean hasPrice = jdbc.sql("select count(*) from subscription.subscription_plan_prices p join subscription.subscription_plans s on s.id = p.plan_id where s.plan_code = 'STUDIO' and p.billing_cycle = 'MONTHLY'")
                .query(Long.class).single() > 0;
        if (!hasPrice) {
            subscriptionService.addPrice(adminId, "STUDIO", new PlanPriceRequest("MONTHLY", 399_000L, null));
        }
    }

    /** Puts the teacher on a confirmed STUDIO plan; returns the paid plan price. STUDIO storage limit is 10 MB. */
    private long goStudio(Long teacher) {
        ensureStudioPrice();
        Map<String, Long> studio = new HashMap<>();
        studio.put("MAX_ACTIVE_STUDENTS", null);
        studio.put("MAX_OPEN_CLASSES", null);
        studio.put("MAX_STORAGE_BYTES", 10 * MB);
        subscriptionService.updateLimits("STUDIO", studio);
        PaymentRequestResponse request = billingService.requestPlan(teacher, "STUDIO", "MONTHLY");
        billingService.confirm(adminId, request.id(), "FT-PLAN");
        return request.amount();
    }

    /** Free teacher buys and the admin confirms the test add-on; returns the teacher add-on. */
    private TeacherStorageAddonResponse freeTeacherWithAddon(Long teacher) {
        PaymentRequestResponse request = billingService.requestStorageAddon(teacher, ADDON, "MONTHLY");
        billingService.confirm(adminId, request.id(), "FT-ADDON");
        entityManager.flush();
        return addonService.teacherAddons(teacher).getFirst();
    }

    /** Instant of the current paid plan period end. */
    private Instant planEnd(Long teacher) {
        entityManager.flush();
        return jdbc.sql("select current_period_end from subscription.teacher_subscriptions where teacher_id = ? and subscription_status = 'ACTIVE'")
                .param(teacher).query((rs, i) -> rs.getTimestamp(1).toInstant()).single();
    }

    // ---------- students ----------

    /** The student limit blocks creating one student more and the count stays at the limit. */
    @Test
    void studentLimitBlocksNewStudent() {
        limits(2L, null, null);
        Long teacher = createTeacher("GV");
        newStudent(teacher, "A");
        newStudent(teacher, "B");
        assertBadRequest(() -> newStudent(teacher, "C"), "Gói hiện tại chỉ cho phép tối đa 2 học viên đang học");
        assertThat(activeStudents(teacher)).isEqualTo(2);
    }

    /** Re-activating an ENDED student is blocked at the limit; a slot freed by ending another student allows new ones. */
    @Test
    void reactivatingEndedStudentIsBlockedAtLimit() {
        limits(2L, null, null);
        Long teacher = createTeacher("GV");
        Long a = newStudent(teacher, "A");
        newStudent(teacher, "B");
        setRelationship(teacher, a, TeacherStudentStatus.ENDED);
        Long c = newStudent(teacher, "C");
        assertThat(c).isNotNull();
        assertBadRequest(() -> setRelationship(teacher, a, TeacherStudentStatus.ACTIVE), "Gói hiện tại chỉ cho phép tối đa 2");
        assertThat(relationship(teacher, a)).isEqualTo(TeacherStudentStatus.ENDED);
    }

    /** Re-activating a PAUSED-to-ACTIVE student has the same guard (PAUSED students do not count as active). */
    @Test
    void reactivatingPausedStudentIsBlockedAtLimit() {
        limits(1L, null, null);
        Long teacher = createTeacher("GV");
        Long a = newStudent(teacher, "A");
        setRelationship(teacher, a, TeacherStudentStatus.PAUSED);
        newStudent(teacher, "B");
        assertBadRequest(() -> setRelationship(teacher, a, TeacherStudentStatus.ACTIVE), "Gói hiện tại chỉ cho phép tối đa 1");
        assertThat(relationship(teacher, a)).isEqualTo(TeacherStudentStatus.PAUSED);
    }

    /** Enrolling an ENDED student is blocked at the limit and re-activates the relation when there is room. */
    @Test
    void enrollingEndedStudentIsGuardedAndReactivates() {
        limits(2L, null, null);
        Long teacher = createTeacher("GV");
        ClassDetailResponse cls = newClass(teacher, "Lớp");
        Long a = newStudent(teacher, "A");
        newStudent(teacher, "B");
        setRelationship(teacher, a, TeacherStudentStatus.ENDED);
        limits(1L, null, null);
        assertBadRequest(() -> teacherStudentService.enroll(teacher, cls.id(), new EnrollRequest(a, null)),
                "Gói hiện tại chỉ cho phép tối đa 1 học viên");
        assertThat(jdbc.sql("select count(*) from classroom.class_enrollments where student_id = ?").param(a)
                .query(Long.class).single()).isZero();
        assertThat(relationship(teacher, a)).isEqualTo(TeacherStudentStatus.ENDED);

        limits(2L, null, null);
        teacherStudentService.enroll(teacher, cls.id(), new EnrollRequest(a, null));
        assertThat(relationship(teacher, a)).isEqualTo(TeacherStudentStatus.ACTIVE);
        assertThat(teacherStudentRepository.findByTeacherIdAndStudentId(teacher, a).orElseThrow().getEndedAt()).isNull();
    }

    /** Approving a class join request is blocked at the limit and the request stays pending. */
    @Test
    void approvingJoinRequestIsBlockedAtLimit() {
        limits(1L, null, null);
        Long teacher = createTeacher("GV");
        ClassDetailResponse cls = newClass(teacher, "Lớp");
        newStudent(teacher, "Có sẵn");
        Long[] account = createStudentAccount("Học viên mới");
        String code = joinCodeRepository.findByClassIdAndActiveTrue(cls.id()).orElseThrow().getJoinCode();
        portalService.requestToJoin(account[0], code);
        entityManager.flush();
        Long requestId = teacherStudentService.pendingJoinRequests(teacher).getFirst().id();
        assertBadRequest(() -> teacherStudentService.reviewJoinRequest(teacher, requestId, new ReviewJoinRequest(true, null)),
                "Gói hiện tại chỉ cho phép tối đa 1");
        assertThat(teacherStudentService.pendingJoinRequests(teacher)).hasSize(1);
    }

    /** Converting an enquiry into a student is blocked at the limit. */
    @Test
    void convertingLeadIsBlockedAtLimit() {
        limits(1L, null, null);
        Long teacher = createTeacher("GV");
        newStudent(teacher, "Có sẵn");
        EnrollmentLead lead = new EnrollmentLead();
        lead.setTeacherId(teacher);
        lead.setContactName("Phụ huynh");
        lead.setStudentName("Bé Lead");
        lead.setPhoneNumber("0901234567");
        lead = leadRepository.save(lead);
        Long leadId = lead.getId();
        assertBadRequest(() -> portfolioService.convertLead(teacher, leadId, new ConvertLeadRequest(null, null)),
                "Gói hiện tại chỉ cho phép tối đa 1");
    }

    // ---------- classes ----------

    /** The open-class limit blocks creating one class more. */
    @Test
    void classLimitBlocksNewClass() {
        limits(null, 1L, null);
        Long teacher = createTeacher("GV");
        newClass(teacher, "Lớp 1");
        assertBadRequest(() -> newClass(teacher, "Lớp 2"), "Gói hiện tại chỉ cho phép tối đa 1 lớp đang mở");
    }

    /** Re-opening an ENDED class is blocked at the limit; pausing and resuming an open class is not. */
    @Test
    void reopeningEndedClassIsBlockedButPauseResumeIsNot() {
        limits(null, 1L, null);
        Long teacher = createTeacher("GV");
        ClassDetailResponse a = newClass(teacher, "A");
        classroomService.changeStatus(teacher, a.id(), ClassStatus.ENDED);
        ClassDetailResponse b = newClass(teacher, "B");
        assertBadRequest(() -> classroomService.changeStatus(teacher, a.id(), ClassStatus.ACTIVE), "Gói hiện tại chỉ cho phép tối đa 1 lớp");
        assertBadRequest(() -> classroomService.changeStatus(teacher, a.id(), ClassStatus.PAUSED), "Gói hiện tại chỉ cho phép tối đa 1 lớp");
        assertThat(classroomService.changeStatus(teacher, b.id(), ClassStatus.PAUSED).classStatus()).isEqualTo(ClassStatus.PAUSED);
        assertThat(classroomService.changeStatus(teacher, b.id(), ClassStatus.ACTIVE).classStatus()).isEqualTo(ClassStatus.ACTIVE);
    }

    // ---------- storage ----------

    /** Materials over the storage limit are rejected and the cache keeps the real usage. */
    @Test
    void materialOverStorageLimitIsRejected() {
        limits(null, null, 3000L);
        Long teacher = createTeacher("GV");
        uploadMaterial(teacher, 2000);
        assertBadRequest(() -> uploadMaterial(teacher, 1500), "Vượt dung lượng lưu trữ");
        assertThat(cachedUsed(teacher)).isEqualTo(2000);
    }

    /** Report templates count towards the quota and deleting one frees it and its file. */
    @Test
    void reportTemplateCountsAndDeleteFreesStorage() {
        Long teacher = createTeacher("GV");
        byte[] xlsx = reportTemplateService.sample(ReportTemplate.DataSource.CLASS_ROSTER).content();
        TemplateResponse template = reportTemplateService.upload(teacher, "Mẫu", null, ReportTemplate.DataSource.CLASS_ROSTER, "m.xlsx", xlsx);
        entityManager.flush();
        UsageResponse usage = quotaService.usage(teacher);
        assertThat(usage.storage().reportTemplateBytes()).isEqualTo(xlsx.length);
        assertThat(cachedUsed(teacher)).isEqualTo(xlsx.length);

        reportTemplateService.delete(teacher, template.id());
        entityManager.flush();
        assertThat(cachedUsed(teacher)).isZero();
        assertThat(quotaService.usage(teacher).storage().reportTemplateBytes()).isZero();
        assertThat(jdbc.sql("select count(*) from common.stored_files where owner_user_id = ? and file_purpose = 'REPORT_TEMPLATE' and deleted_at is null")
                .param(teacher).query(Long.class).single()).isZero();
    }

    /** A template that would exceed the storage limit is rejected and nothing is created. */
    @Test
    void reportTemplateOverStorageLimitIsRejected() {
        Long teacher = createTeacher("GV");
        byte[] xlsx = reportTemplateService.sample(ReportTemplate.DataSource.CLASS_ROSTER).content();
        limits(null, null, (long) xlsx.length - 1);
        assertBadRequest(() -> reportTemplateService.upload(teacher, "Mẫu", null, ReportTemplate.DataSource.CLASS_ROSTER, "m.xlsx", xlsx),
                "Vượt dung lượng lưu trữ");
        assertThat(reportTemplateService.templates(teacher)).isEmpty();
    }

    /** Portfolio images count; the profile cache is not overwritten by Hibernate; replacing counts only the difference. */
    @Test
    void avatarCountsAndTeacherProfileDoesNotOverwriteCache() {
        Long teacher = createTeacher("GV");
        teacherPageService.uploadImage(teacher, StoredFile.Purpose.TEACHER_AVATAR, "a.png", "image/png", new byte[1000]);
        entityManager.flush();
        assertThat(cachedUsed(teacher)).isEqualTo(1000);
        assertThat(quotaService.usage(teacher).storage().pageImageBytes()).isEqualTo(1000);

        limits(null, null, 1000L);
        teacherPageService.uploadImage(teacher, StoredFile.Purpose.TEACHER_AVATAR, "b.png", "image/png", new byte[400]);
        entityManager.flush();
        assertThat(cachedUsed(teacher)).isEqualTo(400);

        teacherPageService.deleteImage(teacher, StoredFile.Purpose.TEACHER_AVATAR);
        entityManager.flush();
        assertThat(cachedUsed(teacher)).isZero();
    }

    /** A cover image over the limit is rejected. */
    @Test
    void coverOverStorageLimitIsRejected() {
        limits(null, null, 500L);
        Long teacher = createTeacher("GV");
        assertBadRequest(() -> teacherPageService.uploadImage(teacher, StoredFile.Purpose.TEACHER_COVER, "c.png", "image/png", new byte[1000]),
                "Vượt dung lượng lưu trữ");
    }

    /** System-generated files and feedback screenshots never count towards the quota. */
    @Test
    void systemFilesDoNotCount() {
        Long teacher = createTeacher("GV");
        storageService.store(teacher, StoredFile.Purpose.RECEIPT_PDF, "r.pdf", "application/pdf", new byte[500], null);
        storageService.store(teacher, StoredFile.Purpose.REPORT_OUTPUT, "o.xlsx", "application/octet-stream", new byte[500], null);
        storageService.store(teacher, StoredFile.Purpose.FEEDBACK_SCREENSHOT, "s.png", "image/png", new byte[500], null);
        quotaService.refreshStorageUsage(teacher);
        assertThat(cachedUsed(teacher)).isZero();
        assertThat(quotaService.storageUsed(teacher)).isZero();
    }

    // ---------- add-ons ----------

    /** A Free teacher's add-on request is pending, charges the monthly price and does not raise the limit until confirmed. */
    @Test
    void addonRequestIsPendingAndDoesNotRaiseLimit() {
        limits(null, null, 3000L);
        createAddon(MB);
        Long teacher = createTeacher("GV");
        uploadMaterial(teacher, 2500);
        PaymentRequestResponse request = billingService.requestStorageAddon(teacher, ADDON, "MONTHLY");
        assertThat(request.status()).isEqualTo("PENDING");
        assertThat(request.paymentKind()).isEqualTo("STORAGE_ADDON");
        assertThat(request.amount()).isEqualTo(10_000L);
        assertThat(request.description()).startsWith("Dung lượng ");
        assertThat(request.storageAddonLines()).hasSize(1);
        assertThat(quotaService.effectiveStorageLimit(teacher)).isEqualTo(3000L);
    }

    /** Confirming an add-on raises the limit, allows more uploads, notifies the teacher and shows in the admin list. */
    @Test
    void confirmedAddonRaisesTheLimit() {
        limits(null, null, 3000L);
        createAddon(MB);
        Long teacher = createTeacher("GV");
        uploadMaterial(teacher, 2500);
        PaymentRequestResponse request = billingService.requestStorageAddon(teacher, ADDON, "MONTHLY");
        assertThat(billingService.adminPayments(true)).filteredOn(p -> p.id().equals(request.id()))
                .singleElement().satisfies(p -> {
                    assertThat(p.paymentKind()).isEqualTo("STORAGE_ADDON");
                    assertThat(p.description()).startsWith("Dung lượng ");
                    assertThat(p.storageAddonLines()).hasSize(1);
                });
        PaymentRequestResponse confirmed = billingService.confirm(adminId, request.id(), "FT1");
        assertThat(confirmed.status()).isEqualTo("CONFIRMED");
        assertThat(quotaService.effectiveStorageLimit(teacher)).isEqualTo(3000L + MB);
        TeacherStorageAddonResponse addon = addonService.teacherAddons(teacher).getFirst();
        assertThat(addon.status()).isEqualTo("ACTIVE");
        assertThat(Duration.between(Instant.now(), addon.periodEnd()).toDays()).isBetween(27L, 31L);
        uploadMaterial(teacher, 500 * 1024);
        assertThat(notifications(teacher, "STORAGE_ADDON_ACTIVATED")).isEqualTo(1);
        assertThat(billingService.adminPayments(false)).filteredOn(p -> p.id().equals(request.id()))
                .singleElement().extracting(PaymentRequestResponse::status).isEqualTo("CONFIRMED");
    }

    /** Rejecting an add-on request creates nothing and leaves the limit unchanged. */
    @Test
    void rejectedAddonCreatesNothing() {
        limits(null, null, 3000L);
        createAddon(MB);
        Long teacher = createTeacher("GV");
        PaymentRequestResponse request = billingService.requestStorageAddon(teacher, ADDON, "MONTHLY");
        assertThat(billingService.reject(adminId, request.id(), "Không thấy tiền").status()).isEqualTo("FAILED");
        assertThat(addonService.teacherAddons(teacher)).isEmpty();
        assertThat(quotaService.effectiveStorageLimit(teacher)).isEqualTo(3000L);
    }

    /** An add-on past its end stops counting immediately; the job then marks it EXPIRED and notifies. */
    @Test
    void expiredAddonStopsCountingAndJobExpiresIt() {
        limits(null, null, 3000L);
        createAddon(MB);
        Long teacher = createTeacher("GV");
        TeacherStorageAddonResponse addon = freeTeacherWithAddon(teacher);
        assertThat(quotaService.effectiveStorageLimit(teacher)).isEqualTo(3000L + MB);
        jdbc.sql("update subscription.teacher_storage_addons set period_start = now() - interval '2 days', period_end = now() - interval '1 minute' where id = ?")
                .param(addon.id()).update();
        assertThat(quotaService.effectiveStorageLimit(teacher)).isEqualTo(3000L);
        assertThat(addonService.expireEndedAddons()).isGreaterThanOrEqualTo(1);
        assertThat(jdbc.sql("select addon_status from subscription.teacher_storage_addons where id = ?").param(addon.id())
                .query(String.class).single()).isEqualTo("EXPIRED");
        assertThat(notifications(teacher, "STORAGE_ADDON_EXPIRED")).isEqualTo(1);
    }

    /** After an add-on expires the data is kept and readable (also by students) but new uploads are blocked. */
    @Test
    void overLimitAfterAddonExpiryKeepsDataAndBlocksUploads() {
        limits(null, null, 3000L);
        createAddon(3 * MB);
        Long teacher = createTeacher("GV");
        ClassDetailResponse cls = newClass(teacher, "Lớp");
        Long[] account = createStudentAccount("HV");
        enrollAccount(teacher, account[1], cls.id());
        TeacherStorageAddonResponse addon = freeTeacherWithAddon(teacher);
        MaterialResponse material = uploadMaterial(teacher, (int) (2 * MB));
        materialService.share(teacher, material.id(), new ShareRequest(Set.of(cls.id()), Set.of()));
        entityManager.flush();
        jdbc.sql("update subscription.teacher_storage_addons set period_start = now() - interval '2 days', period_end = now() - interval '1 minute' where id = ?")
                .param(addon.id()).update();
        addonService.expireEndedAddons();

        StoredFile file = materialService.file(teacher, material.id());
        assertThat(materialService.read(file)).hasSize((int) (2 * MB));
        assertThat(materialService.fileForStudent(account[0], material.id()).getId()).isEqualTo(file.getId());
        UsageResponse usage = quotaService.usage(teacher);
        assertThat(usage.overLimit()).isTrue();
        assertThat(usage.storage().overLimit()).isTrue();
        assertBadRequest(() -> uploadMaterial(teacher, 1), "Vượt dung lượng lưu trữ");
        materialService.delete(teacher, material.id());
        assertThat(quotaService.storageUsed(teacher)).isZero();
    }

    /** An expired paid plan falls back to Free: classes beyond the limit are kept, but no new class can be created. */
    @Test
    void expiredPlanKeepsClassesAndBlocksNewOnes() {
        Long teacher = createTeacher("GV");
        goStudio(teacher);
        ClassDetailResponse a = newClass(teacher, "A");
        newClass(teacher, "B");
        newClass(teacher, "C");
        limits(null, 1L, null);
        entityManager.flush();
        jdbc.sql("update subscription.teacher_subscriptions set current_period_start = now() - interval '40 days', current_period_end = now() - interval '1 hour' where teacher_id = ? and subscription_status = 'ACTIVE'")
                .param(teacher).update();
        assertThat(billingService.expireEndedSubscriptions()).isGreaterThanOrEqualTo(1);

        assertThat(subscriptionService.teacherPlan(teacher).planCode()).isEqualTo("FREE");
        UsageResponse usage = quotaService.usage(teacher);
        assertThat(usage.classes().used()).isEqualTo(3);
        assertThat(usage.classes().overLimit()).isTrue();
        assertThat(usage.overLimit()).isTrue();
        assertBadRequest(() -> newClass(teacher, "D"), "Gói hiện tại chỉ cho phép tối đa 1 lớp");
        assertThat(classroomService.changeStatus(teacher, a.id(), ClassStatus.PAUSED).classStatus()).isEqualTo(ClassStatus.PAUSED);
    }

    /** On a paid plan the add-on is priced for the remaining period and ends with the plan. */
    @Test
    void addonOnPaidPlanIsProratedAndAlignedWithThePlan() {
        createAddon(MB);
        Long teacher = createTeacher("GV");
        goStudio(teacher);
        PaymentRequestResponse request = billingService.requestStorageAddon(teacher, ADDON, null);
        assertThat(request.storageAddonLines()).singleElement().extracting(l -> l.lineType()).isEqualTo("PURCHASE_UNTIL_PLAN_END");
        assertThat(request.amount()).isBetween(1000L, 10_000L);
        assertThat(request.amount() % 1000).isZero();
        assertThat(request.coveredPeriodEnd()).isEqualTo(planEnd(teacher));
        billingService.confirm(adminId, request.id(), "FT-A");
        assertThat(addonService.teacherAddons(teacher).getFirst().periodEnd()).isEqualTo(planEnd(teacher));
    }

    /** A paid-plan teacher cannot renew an add-on on its own. */
    @Test
    void addonRenewalOnPaidPlanIsRejected() {
        createAddon(MB);
        Long teacher = createTeacher("GV");
        goStudio(teacher);
        billingService.confirm(adminId, billingService.requestStorageAddon(teacher, ADDON, null).id(), "FT-A");
        Long addonId = addonService.teacherAddons(teacher).getFirst().id();
        assertBadRequest(() -> billingService.requestStorageAddonRenewal(teacher, addonId, "MONTHLY"),
                "Dung lượng mua thêm được gia hạn cùng gói hiện tại");
    }

    /** Renewing the plan merges active add-ons (full price), extends them and keeps the plan's locked price clean. */
    @Test
    void planRenewalMergesAddonsByDefault() {
        createAddon(MB);
        Long teacher = createTeacher("GV");
        long planPrice = goStudio(teacher);
        billingService.confirm(adminId, billingService.requestStorageAddon(teacher, ADDON, null).id(), "FT-A");
        PaymentRequestResponse renewal = billingService.requestPlan(teacher, "STUDIO", "MONTHLY", null);
        assertThat(renewal.amount()).isEqualTo(planPrice + 10_000L);
        assertThat(renewal.storageAddonLines()).singleElement().extracting(l -> l.lineType()).isEqualTo("RENEW_WITH_PLAN");
        billingService.confirm(adminId, renewal.id(), "FT-R");
        assertThat(jdbc.sql("select locked_price_amount from subscription.teacher_subscriptions where teacher_id = ? and subscription_status = 'ACTIVE'")
                .param(teacher).query(Long.class).single()).isEqualTo(planPrice);
        assertThat(addonService.teacherAddons(teacher).getFirst().periodEnd()).isEqualTo(planEnd(teacher));
    }

    /** Renewing the plan with an empty add-on list leaves the add-on's period untouched and charges only the plan. */
    @Test
    void planRenewalCanSkipAddons() {
        createAddon(MB);
        Long teacher = createTeacher("GV");
        long planPrice = goStudio(teacher);
        billingService.confirm(adminId, billingService.requestStorageAddon(teacher, ADDON, null).id(), "FT-A");
        Instant addonEnd = addonService.teacherAddons(teacher).getFirst().periodEnd();
        PaymentRequestResponse renewal = billingService.requestPlan(teacher, "STUDIO", "MONTHLY", List.of());
        assertThat(renewal.amount()).isEqualTo(planPrice);
        assertThat(renewal.storageAddonLines()).isEmpty();
        billingService.confirm(adminId, renewal.id(), "FT-R");
        assertThat(addonService.teacherAddons(teacher).getFirst().periodEnd()).isEqualTo(addonEnd);
    }

    /** Sets the STUDIO limits (students/classes unlimited) with the given storage limit (null = unlimited) and a price. */
    private void studioWithStorage(Long storage) {
        ensureStudioPrice();
        Map<String, Long> studio = new HashMap<>();
        studio.put("MAX_ACTIVE_STUDENTS", null);
        studio.put("MAX_OPEN_CLASSES", null);
        studio.put("MAX_STORAGE_BYTES", storage);
        subscriptionService.updateLimits("STUDIO", studio);
    }

    /** Current STUDIO monthly price. */
    private long studioMonthlyPrice() {
        return jdbc.sql("""
                        select p.price_amount from subscription.subscription_plan_prices p
                        join subscription.subscription_plans s on s.id = p.plan_id
                        where s.plan_code = 'STUDIO' and p.billing_cycle = 'MONTHLY' and p.cancelled_at is null and p.effective_from <= clock_timestamp()
                        order by p.effective_from desc limit 1
                        """).query(Long.class).single();
    }

    /** A yearly add-on bought on Free already covers a new monthly plan period: it is not charged (and cannot be listed). */
    @Test
    void yearlyFreeAddonIsNotChargedWithMonthlyPlan() {
        createAddon(MB);
        Long teacher = createTeacher("GV");
        billingService.confirm(adminId, billingService.requestStorageAddon(teacher, ADDON, "YEARLY").id(), "FT-Y");
        entityManager.flush();
        Long addonId = addonService.teacherAddons(teacher).getFirst().id();
        studioWithStorage(10 * MB);
        assertBadRequest(() -> billingService.requestPlan(teacher, "STUDIO", "MONTHLY", List.of(addonId)), "Dung lượng");
        PaymentRequestResponse request = billingService.requestPlan(teacher, "STUDIO", "MONTHLY", null);
        assertThat(request.storageAddonLines()).isEmpty();
        assertThat(request.amount()).isEqualTo(studioMonthlyPrice());
    }

    /** A target plan with unlimited storage never charges add-ons (default merge is empty, explicit ids are rejected). */
    @Test
    void unlimitedStorageTargetPlanDoesNotChargeAddons() {
        createAddon(MB);
        Long teacher = createTeacher("GV");
        Long addonId = freeTeacherWithAddon(teacher).id();
        studioWithStorage(null);
        assertBadRequest(() -> billingService.requestPlan(teacher, "STUDIO", "MONTHLY", List.of(addonId)),
                "Gói này không giới hạn dung lượng");
        PaymentRequestResponse request = billingService.requestPlan(teacher, "STUDIO", "MONTHLY", null);
        assertThat(request.storageAddonLines()).isEmpty();
        assertThat(request.amount()).isEqualTo(studioMonthlyPrice());
    }

    /** A Free teacher must choose a cycle, and only one request may be pending. */
    @Test
    void freeAddonNeedsCycleAndSinglePendingRequest() {
        createAddon(MB);
        Long teacher = createTeacher("GV");
        assertBadRequest(() -> billingService.requestStorageAddon(teacher, ADDON, null), "Chọn chu kỳ thanh toán");
        billingService.requestStorageAddon(teacher, ADDON, "MONTHLY");
        assertBadRequest(() -> billingService.requestStorageAddon(teacher, ADDON, "MONTHLY"), "Bạn đang có một yêu cầu chờ xác nhận");
    }

    /** A plan without a storage limit cannot sell an add-on. */
    @Test
    void unlimitedStoragePlanCannotBuyAddon() {
        limits(null, null, null);
        createAddon(MB);
        Long teacher = createTeacher("GV");
        assertBadRequest(() -> billingService.requestStorageAddon(teacher, ADDON, "MONTHLY"), "Gói hiện tại không giới hạn dung lượng");
    }

    /** Prorated price formula: half period, under one day, full period, and the 1.000 floor with rounding up. */
    @Test
    void proratedPriceFormula() {
        ZoneId zone = ZoneId.of("Asia/Ho_Chi_Minh");
        Instant end = LocalDate.of(2026, 4, 30).atStartOfDay(zone).toInstant();
        Instant cycleStart = LocalDate.of(2026, 3, 30).atStartOfDay(zone).toInstant();
        Duration cycle = Duration.between(cycleStart, end);
        assertThat(StorageAddonService.proratedPrice(100_000, end.minus(cycle.dividedBy(2)), end, "MONTHLY", zone)).isEqualTo(50_000);
        assertThat(StorageAddonService.proratedPrice(99_000, end.minus(cycle.dividedBy(2)), end, "MONTHLY", zone)).isEqualTo(50_000);
        assertThat(StorageAddonService.proratedPrice(100_000, end.minus(Duration.ofHours(23)), end, "MONTHLY", zone)).isEqualTo(-1);
        assertThat(StorageAddonService.proratedPrice(100_000, cycleStart, end, "MONTHLY", zone)).isEqualTo(100_000);
        assertThat(StorageAddonService.proratedPrice(100_000, end.minus(Duration.ofDays(1)), end, "MONTHLY", zone)).isEqualTo(4000);
    }

    /** The reminder goes out once for a Free teacher's add-on and never for a paid-plan teacher's add-on. */
    @Test
    void addonReminderOnlyForFreeTeachersAndOnlyOnce() {
        createAddon(MB);
        Long free = createTeacher("Free");
        TeacherStorageAddonResponse freeAddon = freeTeacherWithAddon(free);
        jdbc.sql("update subscription.teacher_storage_addons set period_end = now() + interval '3 days' where id = ?")
                .param(freeAddon.id()).update();
        Long paid = createTeacher("Paid");
        goStudio(paid);
        billingService.confirm(adminId, billingService.requestStorageAddon(paid, ADDON, null).id(), "FT-A");
        Long paidAddonId = addonService.teacherAddons(paid).getFirst().id();
        jdbc.sql("update subscription.teacher_storage_addons set period_end = now() + interval '3 days' where id = ?")
                .param(paidAddonId).update();

        addonService.sendAddonRenewalReminders();
        addonService.sendAddonRenewalReminders();
        assertThat(notifications(free, "STORAGE_ADDON_RENEWAL_REMINDER")).isEqualTo(1);
        assertThat(notifications(paid, "STORAGE_ADDON_RENEWAL_REMINDER")).isZero();
    }

    // ---------- API / tenant ----------

    /** Each teacher sees only their own usage numbers. */
    @Test
    void usageEndpointIsPerTeacher() throws Exception {
        Long a = createTeacher("A");
        Long b = createTeacher("B");
        newStudent(a, "HV1");
        newStudent(a, "HV2");
        entityManager.flush();
        mockMvc.perform(get("/api/v1/teacher/usage").header("Authorization", bearer(a, UserRole.TEACHER)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.students.used").value(2));
        mockMvc.perform(get("/api/v1/teacher/usage").header("Authorization", bearer(b, UserRole.TEACHER)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.students.used").value(0));
    }

    /** Students are forbidden and anonymous callers unauthorized on the teacher usage endpoint. */
    @Test
    void usageEndpointRoleChecks() throws Exception {
        Long[] account = createStudentAccount("HV");
        mockMvc.perform(get("/api/v1/teacher/usage").header("Authorization", bearer(account[0], UserRole.STUDENT)))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/teacher/usage")).andExpect(status().isUnauthorized());
    }

    /** Another teacher gets 404 when renewing, merging or cancelling teacher A's add-on data. */
    @Test
    void otherTeacherGets404ForAddonResources() throws Exception {
        createAddon(MB);
        Long a = createTeacher("A");
        Long b = createTeacher("B");
        String tokenB = bearer(b, UserRole.TEACHER);
        Long addonOfA = freeTeacherWithAddon(a).id();
        mockMvc.perform(post("/api/v1/teacher/billing/storage-addons/{id}/renewal-requests", addonOfA).header("Authorization", tokenB)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"billingCycle\":\"MONTHLY\"}"))
                .andExpect(status().isNotFound());

        ensureStudioPrice();
        mockMvc.perform(post("/api/v1/teacher/billing/requests").header("Authorization", tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"planCode\":\"STUDIO\",\"billingCycle\":\"MONTHLY\",\"storageAddonIds\":[" + addonOfA + "]}"))
                .andExpect(status().isNotFound());

        PaymentRequestResponse pendingOfA = billingService.requestStorageAddon(a, ADDON, "MONTHLY");
        mockMvc.perform(delete("/api/v1/teacher/billing/requests/{id}", pendingOfA.id()).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        assertThat(billingService.pendingPaymentForTeacher(b, pendingOfA.id())).isEmpty();
        assertThat(billingService.pendingPaymentForTeacher(a, pendingOfA.id())).isPresent();
    }

    /** Teachers cannot use the admin add-on catalog; the admin sees it with holder counts. */
    @Test
    void adminCatalogIsAdminOnly() throws Exception {
        createAddon(MB);
        Long teacher = createTeacher("GV");
        String tokenT = bearer(teacher, UserRole.TEACHER);
        mockMvc.perform(get("/api/v1/admin/storage-addons").header("Authorization", tokenT)).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/admin/storage-addons").header("Authorization", tokenT)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addonCode\":\"X1\",\"addonName\":\"X\",\"extraBytes\":1,\"monthlyPrice\":1,\"yearlyPrice\":1}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/admin/storage-addons").header("Authorization", bearer(adminId, UserRole.ADMIN)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.addonCode=='" + ADDON + "')].activeHolderCount").isNotEmpty());
    }

    /** The public catalog needs no token and hides add-ons that are no longer sold. */
    @Test
    void publicCatalogHidesInactiveAddons() throws Exception {
        createAddon(MB);
        addonService.create(adminId, new StorageAddonRequest("PLUS_OFF", "Ngừng bán", MB, 5000L, 50_000L, null, false));
        mockMvc.perform(get("/api/v1/public/storage-addons")).andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.addonCode=='" + ADDON + "')]").isNotEmpty())
                .andExpect(jsonPath("$[?(@.addonCode=='PLUS_OFF')]").isEmpty());
    }

    /** An old client body without storageAddonIds still works (null = merge all add-ons). */
    @Test
    void oldPlanRequestBodyStillWorks() throws Exception {
        ensureStudioPrice();
        Long teacher = createTeacher("GV");
        mockMvc.perform(post("/api/v1/teacher/billing/requests").header("Authorization", bearer(teacher, UserRole.TEACHER))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"planCode\":\"STUDIO\",\"billingCycle\":\"MONTHLY\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
    }

    /** Duplicate add-on codes give 409 and invalid plan limits give 400. */
    @Test
    void adminValidation() throws Exception {
        createAddon(MB);
        String admin = bearer(adminId, UserRole.ADMIN);
        mockMvc.perform(post("/api/v1/admin/storage-addons").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"addonCode\":\"" + ADDON + "\",\"addonName\":\"Trùng\",\"extraBytes\":1000,\"monthlyPrice\":1000,\"yearlyPrice\":10000}"))
                .andExpect(status().isConflict());
        mockMvc.perform(put("/api/v1/admin/plans/FREE/limits").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"MAX_STORAGE_BYTES\":-1}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/v1/admin/plans/FREE/limits").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"FOO\":1}"))
                .andExpect(status().isBadRequest());
    }
}
