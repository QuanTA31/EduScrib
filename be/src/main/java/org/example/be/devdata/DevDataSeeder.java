package org.example.be.devdata;

import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.dto.administration.AdminDtos.SubmitFeedbackRequest;
import org.example.be.dto.administration.AdminDtos.UpdateFeedbackRequest;
import org.example.be.entity.administration.UserFeedback;
import org.example.be.service.administration.FeedbackService;
import org.example.be.auth.entity.User;
import org.example.be.auth.entity.UserRole;
import org.example.be.auth.repository.UserRepository;
import org.example.be.auth.service.AuthService;
import org.example.be.dto.classroom.ClassroomDtos.AttendanceItem;
import org.example.be.dto.classroom.ClassroomDtos.AttendanceRowResponse;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.dto.classroom.ClassroomDtos.ClassRequest;
import org.example.be.dto.classroom.ClassroomDtos.CreateSessionRequest;
import org.example.be.dto.classroom.ClassroomDtos.MarkAttendanceRequest;
import org.example.be.dto.classroom.ClassroomDtos.SessionResponse;
import org.example.be.dto.classroom.ClassroomDtos.UpdateSessionRequest;
import org.example.be.dto.classroom.ClassroomDtos.WeeklySlotRequest;
import org.example.be.entity.classroom.ClassSession;
import org.example.be.entity.classroom.SessionAttendance;
import org.example.be.service.classroom.ClassroomService;
import org.example.be.service.classroom.SessionService;
import org.example.be.config.EduscribProperties;
import org.example.be.dto.finance.FinanceDtos.AdjustmentRequest;
import org.example.be.dto.finance.FinanceDtos.BankAccountRequest;
import org.example.be.dto.finance.FinanceDtos.DiscountRequest;
import org.example.be.dto.finance.FinanceDtos.GenerateInvoicesRequest;
import org.example.be.dto.finance.FinanceDtos.InvoiceResponse;
import org.example.be.dto.finance.FinanceDtos.PaymentRequest;
import org.example.be.dto.finance.FinanceDtos.SurchargeRequest;
import org.example.be.dto.finance.FinanceDtos.TuitionOverrideRequest;
import org.example.be.dto.finance.FinanceDtos.TuitionPolicyRequest;
import org.example.be.entity.finance.EnrollmentDiscount;
import org.example.be.entity.finance.EnrollmentSurcharge;
import org.example.be.entity.finance.FeeModel;
import org.example.be.entity.finance.TuitionInvoice;
import org.example.be.entity.finance.TuitionPayment;
import org.example.be.repository.finance.TuitionInvoiceRepository;
import org.example.be.service.finance.EnrollmentTuitionService;
import org.example.be.service.finance.InvoiceService;
import org.example.be.dto.grading.GradingDtos.ComponentRequest;
import org.example.be.dto.grading.GradingDtos.ComponentResponse;
import org.example.be.dto.grading.GradingDtos.GradebookResponse;
import org.example.be.dto.grading.GradingDtos.GradebookRow;
import org.example.be.dto.grading.GradingDtos.ItemRequest;
import org.example.be.dto.grading.GradingDtos.ItemResponse;
import org.example.be.dto.grading.GradingDtos.SaveScoresRequest;
import org.example.be.dto.grading.GradingDtos.ScoreItem;
import org.example.be.service.grading.GradebookService;
import org.example.be.service.portal.StudentPortalService;
import org.example.be.dto.portfolio.PortfolioDtos.LeadRequest;
import org.example.be.service.portfolio.PortfolioService;
import org.example.be.dto.user.StudentDtos.CreateStudentRequest;
import org.example.be.dto.user.StudentDtos.EnrollRequest;
import org.example.be.entity.user.Student;
import org.example.be.entity.user.TeacherProfile;
import org.example.be.entity.user.TeacherStudent;
import org.example.be.repository.user.StudentRepository;
import org.example.be.repository.user.TeacherProfileRepository;
import org.example.be.repository.user.TeacherStudentRepository;
import org.example.be.service.user.TeacherStudentService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Demo data for local testing (profile "dev", only when no teacher exists yet).
 * Accounts are listed in docs/README.md ("Tài khoản demo").
 */
@Slf4j
@Component
@Profile("dev")
@Order(2)
@RequiredArgsConstructor
public class DevDataSeeder implements ApplicationRunner {

    static final String TEACHER_PASSWORD = "Teacher@123";
    static final String STUDENT_PASSWORD = "Student@123";
    private static final long MIB = 1024L * 1024;
    private static final long GIB = 1024L * MIB;

    private final EduscribProperties properties;
    private final UserRepository userRepository;
    private final StudentRepository studentRepository;
    private final TeacherProfileRepository teacherProfileRepository;
    private final TeacherStudentRepository teacherStudentRepository;
    private final AuthService authService;
    private final ClassroomService classroomService;
    private final SessionService sessionService;
    private final TeacherStudentService teacherStudentService;
    private final EnrollmentTuitionService tuitionService;
    private final InvoiceService invoiceService;
    private final GradebookService gradebookService;
    private final StudentPortalService portalService;
    private final PortfolioService portfolioService;
    private final FeedbackService feedbackService;
    private final JdbcClient jdbc;
    private final TuitionInvoiceRepository invoiceRepository;
    private final EntityManager entityManager;
    private final DevDemoExtras demoExtras;

    private final Random random = new Random(42);
    private ZoneId zone;
    private LocalDate today;

    /**
     * Seeds demo teachers, students, classes, attendance, tuition and grades once when dev data is enabled and no
     * teacher exists yet.
     */
    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (properties.devData() == null || !properties.devData().enabled()
                || userRepository.countByRoleAndDeletedAtIsNull(UserRole.TEACHER) > 0) {
            return;
        }
        zone = properties.zoneId();
        today = LocalDate.now(zone);
        log.info("Seeding demo data...");

        configurePlans();

        // ----- teachers -----
        Long ha = createTeacher("gv.ha@eduscrib.local", "Nguyễn Thu Hà",
                "Giáo viên Toán THCS – 8 năm kinh nghiệm luyện thi vào 10",
                "Mình dạy Toán theo hướng hiểu bản chất, nhiều bài tập thực tế. Lớp nhỏ để theo sát từng bạn.");
        Long duc = createTeacher("gv.duc@eduscrib.local", "Trần Minh Đức",
                "Giáo viên Tiếng Anh giao tiếp – IELTS 8.0", "Lớp tiếng Anh giao tiếp cho học sinh THCS/THPT.");
        jdbc.sql("update subscription.teacher_subscriptions set plan_id = (select id from subscription.subscription_plans where plan_code = 'PRO') where teacher_id = ?")
                .param(ha).update();
        jdbc.sql("""
                        insert into identity.teacher_experiences (teacher_id, title, organization, start_year, end_year, description, display_order) values
                        (?, 'Giáo viên Toán', 'Trường THCS Nguyễn Du, Hà Nội', 2016, 2022, 'Chủ nhiệm và bồi dưỡng học sinh giỏi Toán 9.', 0),
                        (?, 'Gia sư Toán tự do', null, 2022, null, 'Dạy nhóm nhỏ lớp 3–9, luyện thi vào 10.', 1)
                        """).params(ha, ha).update();
        tuitionService.addBankAccount(ha, new BankAccountRequest("970436", "Vietcombank", "0011004455667", "Nguyen Thu Ha", true));
        tuitionService.addBankAccount(duc, new BankAccountRequest("970422", "MB Bank", "1234567890", "Tran Minh Duc", true));

        // ----- students with accounts (login by username or email) -----
        Long minhAnh = createStudentAccount("minhanh", null, "Minh Anh");
        Long baoLam = createStudentAccount("baolam", null, "Bảo Lâm");
        Long khanhLinh = createStudentAccount(null, "hs.linh@eduscrib.local", "Khánh Linh");
        Long giaHuy = createStudentAccount("giahuy", null, "Gia Huy");
        createStudentAccount("hocvienmoi", null, "Học viên mới");

        // ----- classes of teacher Hà -----
        LocalDate start10 = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(10);
        ClassDetailResponse toan6 = classroomService.createClass(ha, classRequest("Toán 6A", "Toán", "Lớp 6",
                "Nắm chắc kiến thức Toán 6, luyện tư duy giải bài toán thực tế.", 12, start10, true,
                List.of(slot(1, "18:00", "19:30"), slot(4, "18:00", "19:30")),
                new TuitionPolicyRequest(FeeModel.PER_SESSION, 150_000L, null, false, false, 7, null)));
        ClassDetailResponse luyenThi = classroomService.createClass(ha, classRequest("Luyện thi vào 10 – Toán", "Toán", "Lớp 9",
                "Ôn tập theo chuyên đề và luyện đề thi vào lớp 10.", 15, start10.plusWeeks(2), true,
                List.of(slot(2, "19:00", "20:30"), slot(6, "08:00", "09:30")),
                new TuitionPolicyRequest(FeeModel.MONTHLY, 1_200_000L, null, false, false, 10, null)));
        ClassDetailResponse toan3 = classroomService.createClass(ha, classRequest("Toán 3 – nhóm nhỏ", "Toán", "Lớp 3",
                null, 4, start10.plusWeeks(4), false,
                List.of(slot(3, "17:00", "18:00")),
                new TuitionPolicyRequest(FeeModel.PREPAID_PACKAGE, 1_600_000L, 10, false, false, 7, null)));

        // Account-less students managed by the teacher ("management only": no notifications)
        managedStudent(ha, "Bé Na", toan3.id(), start10.plusWeeks(4));
        managedStudent(ha, "Minh Khoa", toan3.id(), start10.plusWeeks(4));
        managedStudent(ha, "Tuấn Kiệt", toan6.id(), start10);
        managedStudent(ha, "Hoàng Nam", toan6.id(), start10);
        Long phuongThao = managedStudent(ha, "Phương Thảo", toan6.id(), start10);
        managedStudent(ha, "Đức Anh", luyenThi.id(), start10.plusWeeks(2));
        Long ngocHan = managedStudent(ha, "Ngọc Hân", luyenThi.id(), start10.plusWeeks(2));

        enrollAccount(ha, minhAnh, toan6.id(), start10);
        enrollAccount(ha, baoLam, toan6.id(), start10);
        enrollAccount(ha, baoLam, luyenThi.id(), start10.plusWeeks(2));
        enrollAccount(ha, khanhLinh, luyenThi.id(), start10.plusWeeks(2));
        enrollAccount(ha, giaHuy, toan3.id(), start10.plusWeeks(4)); // sees his prepaid balance in /learn/tuition

        // ----- class of teacher Đức (Minh Anh studies with two teachers; Monday overlaps Toán 6A) -----
        ClassDetailResponse english = classroomService.createClass(duc, classRequest("Tiếng Anh giao tiếp B1", "Tiếng Anh", "THCS",
                "Giao tiếp tự tin qua tình huống thực tế.", 10, start10.plusWeeks(1), true,
                List.of(slot(1, "19:00", "20:30"), slot(5, "19:00", "20:30")),
                new TuitionPolicyRequest(FeeModel.MONTHLY, 900_000L, null, false, false, 7, null)));
        enrollAccount(duc, minhAnh, english.id(), start10.plusWeeks(1));
        enrollAccount(duc, khanhLinh, english.id(), start10.plusWeeks(1));
        managedStudent(duc, "Thu Trang", english.id(), start10.plusWeeks(1));

        // ----- sessions: attendance for the past, one cancellation + makeup, one extra lesson -----
        for (Long classId : List.of(toan6.id(), luyenThi.id(), toan3.id())) {
            markPastAttendance(ha, classId);
        }
        markPastAttendance(duc, english.id());
        cancelAndMakeup(ha, toan6.id());
        sessionService.createSession(ha, luyenThi.id(), new CreateSessionRequest(today.plusDays(3), LocalTime.of(14, 0),
                LocalTime.of(16, 0), ClassSession.Type.EXTRA, null, "Buổi ôn tập thêm trước thi thử"));

        // ----- tuition: discounts, adjustments, invoices, payments -----
        Long thaoEnrollment = enrollmentId(toan6.id(), phuongThao);
        tuitionService.addDiscount(ha, thaoEnrollment, new DiscountRequest(EnrollmentDiscount.Type.PERCENTAGE, 10L,
                "Anh chị em cùng học", start10, null));
        tuitionService.addDiscount(ha, enrollmentId(luyenThi.id(), ngocHan), new DiscountRequest(
                EnrollmentDiscount.Type.FIXED_AMOUNT, 200_000L, "Hỗ trợ hoàn cảnh", start10, null));
        YearMonth lastMonth = YearMonth.from(today).minusMonths(1);
        tuitionService.addAdjustment(ha, enrollmentId(toan6.id(), baoLam), new AdjustmentRequest(1, null,
                "Dạy thêm 1 buổi chưa xếp lịch", lastMonth.atDay(20)));
        // Per-student fee changes: custom fee, fee increase, priced extra sessions in a monthly class
        tuitionService.setOverride(ha, enrollmentId(luyenThi.id(), managedStudentId("Đức Anh")),
                new TuitionOverrideRequest(1_000_000L, null, null, "Học phí cũ từ năm trước"));
        tuitionService.addSurcharge(ha, enrollmentId(toan6.id(), managedStudentId("Tuấn Kiệt")), new SurchargeRequest(
                EnrollmentSurcharge.Type.FIXED_AMOUNT, 50_000L, "Phí tài liệu luyện đề", start10, null));
        tuitionService.addAdjustment(ha, enrollmentId(luyenThi.id(), khanhLinh), new AdjustmentRequest(2, 150_000L,
                "Học thêm 2 buổi phụ đạo hình học", today.minusDays(5)));

        seedInvoices(ha, toan6.id(), lastMonth.minusMonths(1), 1);
        seedInvoices(ha, toan6.id(), lastMonth, 0);
        seedInvoices(ha, luyenThi.id(), lastMonth, 0);
        seedInvoices(duc, english.id(), lastMonth, 1);
        invoiceService.generate(ha, new GenerateInvoicesRequest(luyenThi.id(), YearMonth.from(today).atDay(1),
                YearMonth.from(today).atEndOfMonth())); // drafts for this month, waiting to be issued
        seedInvoices(ha, toan3.id(), YearMonth.from(start10.plusWeeks(4)), 2); // one 10-session package each
        // Prepaid balance changes: a gift session and a session taught outside the schedule
        tuitionService.addAdjustment(ha, enrollmentId(toan3.id(), managedStudentId("Bé Na")), new AdjustmentRequest(1, null,
                "Tặng 1 buổi do cô nghỉ đột xuất", today.minusDays(3)));
        tuitionService.addAdjustment(ha, enrollmentId(toan3.id(), managedStudentId("Minh Khoa")), new AdjustmentRequest(-1, null,
                "Học kèm riêng 1 buổi ngoài lịch", today.minusDays(2)));

        // ----- grade books -----
        seedToan6Grades(ha, toan6.id());
        seedLuyenThiGrades(ha, luyenThi.id());
        seedEnglishGrades(duc, english.id());

        // ----- join request, leads, feedback -----
        portalService.requestToJoin(userIdOf(giaHuy), classroomService.getClass(ha, toan6.id()).joinCode());
        entityManager.flush(); // the public page service reads SQL views
        String haSlug = teacherProfileRepository.findById(ha).map(TeacherProfile::getPublicSlug).orElseThrow();
        portfolioService.submitLead(haSlug, new LeadRequest("Chị Lan", "Bé Mai (lớp 6)", "0912345678", null,
                "Cho con học thử lớp Toán 6A được không cô?", toan6.id()));
        portfolioService.submitLead(haSlug, new LeadRequest("Anh Tuấn", "Tùng (lớp 9)", null, "tuan.phuhuynh@example.com",
                "Con cần ôn thi vào 10, lớp còn chỗ không ạ?", luyenThi.id()));
        seedFeedback(ha, minhAnh);
        demoExtras.seed(ha, duc, new DevDemoExtras.Classes(toan6.id(), luyenThi.id(), toan3.id()), userIdOf(minhAnh), today);

        log.info("Demo data ready: teachers gv.ha@eduscrib.local / gv.duc@eduscrib.local ({}), students minhanh/baolam/giahuy/hocvienmoi/hocviencu, hs.linh@eduscrib.local ({})",
                TEACHER_PASSWORD, STUDENT_PASSWORD);
    }

    /** Sets demo plan limits, features and descriptions. */
    private void configurePlans() {
        // Demo limits only (real prices/limits are set by the admin): students and classes measure value, storage costs.
        Map<String, Long> studio = new java.util.HashMap<>();
        studio.put("MAX_ACTIVE_STUDENTS", null);
        studio.put("MAX_OPEN_CLASSES", null);
        studio.put("MAX_STORAGE_BYTES", 50L * GIB);
        Map<String, Map<String, Long>> limits = Map.of(
                "FREE", Map.of("MAX_ACTIVE_STUDENTS", 20L, "MAX_OPEN_CLASSES", 3L, "MAX_RECEIPTS_PER_MONTH", 20L,
                        "MAX_STORAGE_BYTES", 500L * MIB),
                "BASIC", Map.of("MAX_ACTIVE_STUDENTS", 80L, "MAX_OPEN_CLASSES", 20L, "MAX_STORAGE_BYTES", 5L * GIB),
                "PRO", Map.of("MAX_ACTIVE_STUDENTS", 200L, "MAX_OPEN_CLASSES", 50L, "MAX_STORAGE_BYTES", 20L * GIB),
                "STUDIO", studio);
        limits.forEach((plan, values) -> values.forEach((code, value) -> jdbc.sql("""
                        insert into subscription.subscription_plan_limits (plan_id, limit_code, limit_value)
                        select id, ?, ? from subscription.subscription_plans where plan_code = ?
                        on conflict do nothing
                        """).params(code, value, plan).update()));
        Map<String, List<String>> features = Map.of(
                "BASIC", List.of("RECEIPT_WITHOUT_BRANDING", "PAYMENT_REMINDER_EMAIL", "TEACHER_PUBLIC_PAGE"),
                "PRO", List.of("RECEIPT_WITHOUT_BRANDING", "PAYMENT_REMINDER_EMAIL", "TEACHER_PUBLIC_PAGE", "CUSTOM_GRADEBOOK"),
                "STUDIO", List.of("RECEIPT_WITHOUT_BRANDING", "PAYMENT_REMINDER_EMAIL", "TEACHER_PUBLIC_PAGE", "CUSTOM_GRADEBOOK", "PRIORITY_SUPPORT"));
        features.forEach((plan, codes) -> codes.forEach(code -> jdbc.sql("""
                        insert into subscription.subscription_plan_features (plan_id, feature_code)
                        select id, ? from subscription.subscription_plans where plan_code = ? on conflict do nothing
                        """).params(code, plan).update()));
        jdbc.sql("update subscription.subscription_plans set plan_description = ? where plan_code = 'FREE'")
                .param("Cho giáo viên mới bắt đầu, quản lý lớp nhỏ").update();
        jdbc.sql("update subscription.subscription_plans set plan_description = ? where plan_code = 'PRO'")
                .param("Đầy đủ công cụ cho gia sư chuyên nghiệp").update();
    }

    /** Creates a demo teacher with a public profile; returns the user id. */
    private Long createTeacher(String email, String fullName, String headline, String biography) {
        User user = authService.createUser(UserRole.TEACHER, email, null, TEACHER_PASSWORD);
        user.setEmailVerifiedAt(Instant.now());
        TeacherProfile profile = authService.createTeacherProfile(user.getId(), fullName);
        profile.setHeadline(headline);
        profile.setBiography(biography);
        profile.setProfilePublic(true);
        profile.setPhoneNumber("0987654321");
        return user.getId();
    }

    /** Registers a demo student account; returns the student profile id. */
    private Long createStudentAccount(String username, String email, String displayName) {
        User user = authService.createUser(UserRole.STUDENT, email, username, STUDENT_PASSWORD);
        if (email != null) {
            user.setEmailVerifiedAt(Instant.now());
        }
        Student student = new Student();
        student.setUserId(user.getId());
        student.setDisplayName(displayName);
        return studentRepository.save(student).getId();
    }

    /** Creates a teacher-managed student (no account) enrolled in a class; returns the student id. */
    private Long managedStudent(Long teacherId, String name, Long classId, LocalDate enrolledOn) {
        Long studentId = teacherStudentService.createStudent(teacherId,
                new CreateStudentRequest(name, null, null, null, true, null)).id();
        teacherStudentService.enroll(teacherId, classId, new EnrollRequest(studentId, enrolledOn));
        return studentId;
    }

    /** Links an account student to the teacher and enrolls them in a class. */
    private void enrollAccount(Long teacherId, Long studentId, Long classId, LocalDate enrolledOn) {
        if (!teacherStudentRepository.existsByTeacherIdAndStudentId(teacherId, studentId)) {
            TeacherStudent relation = new TeacherStudent();
            relation.setTeacherId(teacherId);
            relation.setStudentId(studentId);
            relation.setStudentCode(teacherStudentService.nextStudentCode(teacherId));
            relation.setGuardianName("Phụ huynh " + studentRepository.findById(studentId).map(s -> s.getDisplayName()).orElse(""));
            relation.setGuardianPhone("09" + String.format("%08d", Math.floorMod(studentId * 7919, 100_000_000)));
            teacherStudentRepository.saveAndFlush(relation);
        }
        teacherStudentService.enroll(teacherId, classId, new EnrollRequest(studentId, enrolledOn));
    }

    /** Marks random attendance and a lesson topic for every past, non-cancelled session of the class. */
    private void markPastAttendance(Long teacherId, Long classId) {
        Instant now = Instant.now();
        for (SessionResponse session : sessionService.classSessions(teacherId, classId)) {
            if (!session.endsAt().isBefore(now) || session.sessionStatus() == ClassSession.Status.CANCELLED) {
                continue;
            }
            List<AttendanceRowResponse> roster = sessionService.attendance(teacherId, session.id());
            if (roster.isEmpty()) {
                continue;
            }
            List<AttendanceItem> items = roster.stream().map(r -> new AttendanceItem(r.enrollmentId(), randomStatus(),
                    null)).toList();
            sessionService.markAttendance(teacherId, session.id(), new MarkAttendanceRequest(items));
            sessionService.updateSession(teacherId, session.id(), new UpdateSessionRequest(
                    "Bài " + (random.nextInt(20) + 1) + ": ôn tập và luyện đề", null, null));
        }
    }

    /** Random attendance status: mostly present, some late and absent. */
    private SessionAttendance.Status randomStatus() {
        int roll = random.nextInt(100);
        if (roll < 84) {
            return SessionAttendance.Status.PRESENT;
        }
        if (roll < 90) {
            return SessionAttendance.Status.LATE;
        }
        return roll < 95 ? SessionAttendance.Status.ABSENT_EXCUSED : SessionAttendance.Status.ABSENT_UNEXCUSED;
    }

    /** Cancels the next session after tomorrow and schedules a makeup session the day after it. */
    private void cancelAndMakeup(Long teacherId, Long classId) {
        SessionResponse next = sessionService.classSessions(teacherId, classId).stream()
                .filter(s -> s.startsAt().isAfter(Instant.now().plus(1, ChronoUnit.DAYS))).findFirst().orElseThrow();
        sessionService.cancelSession(teacherId, next.id(), "Cô đi tập huấn");
        LocalDate makeupDay = next.startsAt().atZone(zone).toLocalDate().plusDays(1);
        sessionService.createSession(teacherId, classId, new CreateSessionRequest(makeupDay, LocalTime.of(18, 0),
                LocalTime.of(19, 30), ClassSession.Type.MAKEUP, next.id(), "Dạy bù buổi nghỉ"));
    }

    /** paidPattern: 0 = mixed (paid / partial / unpaid overdue), 1 = all paid, 2 = all paid for a package. */
    private void seedInvoices(Long teacherId, Long classId, YearMonth month, int paidPattern) {
        var generated = invoiceService.generate(teacherId, new GenerateInvoicesRequest(classId, month.atDay(1), month.atEndOfMonth()));
        int index = 0;
        for (InvoiceResponse draft : generated.invoices()) {
            InvoiceResponse issued = invoiceService.issue(teacherId, draft.id());
            LocalDate issuedOn = month.plusMonths(1).atDay(2);
            if (issuedOn.isAfter(today)) {
                issuedOn = today;
            }
            TuitionInvoice entity = invoiceRepository.findById(issued.id()).orElseThrow();
            entity.setIssuedAt(issuedOn.atTime(9, 0).atZone(zone).toInstant());
            entity.setDueDate(issuedOn.plusDays(7));
            if (issued.totalAmount() == 0) {
                continue;
            }
            Instant paidAt = issuedOn.plusDays(3).atTime(20, 15).atZone(zone).toInstant();
            if (paidAt.isAfter(Instant.now())) {
                paidAt = Instant.now();
            }
            int mode = paidPattern == 0 ? index % 3 : 0;
            if (mode == 0) {
                invoiceService.recordPayment(teacherId, issued.id(), new PaymentRequest(issued.totalAmount(), paidAt,
                        index % 2 == 0 ? TuitionPayment.Method.BANK_TRANSFER : TuitionPayment.Method.CASH, null, null));
            } else if (mode == 1) {
                invoiceService.recordPayment(teacherId, issued.id(), new PaymentRequest(issued.totalAmount() / 2, paidAt,
                        TuitionPayment.Method.BANK_TRANSFER, "CK " + issued.invoiceNumber(), "Phụ huynh đóng trước một nửa"));
            }
            index++;
        }
    }

    /** Demo gradebook (components, columns, scores) for the grade-6 math class. */
    private void seedToan6Grades(Long teacherId, Long classId) {
        ComponentResponse mieng = gradebookService.createComponent(teacherId, classId, new ComponentRequest("Kiểm tra miệng", new BigDecimal("10"), null, 0));
        ComponentResponse muoiLam = gradebookService.createComponent(teacherId, classId, new ComponentRequest("15 phút", new BigDecimal("20"), null, 1));
        ComponentResponse giuaKy = gradebookService.createComponent(teacherId, classId, new ComponentRequest("Giữa kỳ", new BigDecimal("30"), null, 2));
        ComponentResponse cuoiKy = gradebookService.createComponent(teacherId, classId, new ComponentRequest("Cuối kỳ", new BigDecimal("40"), null, 3));
        List<Long> miengItems = withExtraItems(teacherId, mieng, 2);
        List<Long> muoiLamItems = withExtraItems(teacherId, muoiLam, 1);
        GradebookResponse book = gradebookService.gradebook(teacherId, classId);
        List<ScoreItem> scores = new ArrayList<>();
        for (GradebookRow row : book.rows()) {
            miengItems.forEach(item -> scores.add(score(item, row.enrollmentId(), 6, 10)));
            muoiLamItems.forEach(item -> scores.add(score(item, row.enrollmentId(), 5, 10)));
            scores.add(score(giuaKy.items().getFirst().id(), row.enrollmentId(), 5, 10));
            if (!row.displayName().equals("Hoàng Nam")) { // one missing final score -> no final grade for him
                scores.add(score(cuoiKy.items().getFirst().id(), row.enrollmentId(), 5, 10));
            }
        }
        gradebookService.saveScores(teacherId, classId, new SaveScoresRequest(scores));
        gradebookService.setPublished(teacherId, mieng.id(), true);
        gradebookService.setPublished(teacherId, muoiLam.id(), true);
    }

    /** Demo gradebook for the exam-prep class. */
    private void seedLuyenThiGrades(Long teacherId, Long classId) {
        ComponentResponse btvn = gradebookService.createComponent(teacherId, classId, new ComponentRequest("Bài tập về nhà", new BigDecimal("30"), null, 0));
        ComponentResponse thiThu = gradebookService.createComponent(teacherId, classId, new ComponentRequest("Thi thử", new BigDecimal("70"), null, 1));
        List<Long> btvnItems = withExtraItems(teacherId, btvn, 3);
        List<Long> thiThuItems = withExtraItems(teacherId, thiThu, 1);
        List<ScoreItem> scores = new ArrayList<>();
        for (GradebookRow row : gradebookService.gradebook(teacherId, classId).rows()) {
            btvnItems.forEach(item -> scores.add(score(item, row.enrollmentId(), 6, 10)));
            thiThuItems.forEach(item -> scores.add(score(item, row.enrollmentId(), 5, 10)));
        }
        gradebookService.saveScores(teacherId, classId, new SaveScoresRequest(scores));
        gradebookService.setPublished(teacherId, thiThu.id(), true);
    }

    /** Demo gradebook for the English class. */
    private void seedEnglishGrades(Long teacherId, Long classId) {
        ComponentResponse speaking = gradebookService.createComponent(teacherId, classId, new ComponentRequest("Speaking", new BigDecimal("50"), null, 0));
        ComponentResponse writing = gradebookService.createComponent(teacherId, classId, new ComponentRequest("Writing", new BigDecimal("50"), null, 1));
        List<ScoreItem> scores = new ArrayList<>();
        for (GradebookRow row : gradebookService.gradebook(teacherId, classId).rows()) {
            scores.add(score(speaking.items().getFirst().id(), row.enrollmentId(), 6, 10));
            scores.add(score(writing.items().getFirst().id(), row.enrollmentId(), 6, 10));
        }
        gradebookService.saveScores(teacherId, classId, new SaveScoresRequest(scores));
        gradebookService.setPublished(teacherId, speaking.id(), true);
        gradebookService.setPublished(teacherId, writing.id(), true);
        gradebookService.setFinalPublished(teacherId, classId, true);
    }

    /** Adds {@code extra} score columns to a component and returns all its column ids. */
    private List<Long> withExtraItems(Long teacherId, ComponentResponse component, int extra) {
        List<Long> ids = new ArrayList<>(List.of(component.items().getFirst().id()));
        for (int i = 2; i <= extra + 1; i++) {
            ItemResponse item = gradebookService.addItem(teacherId, component.id(),
                    new ItemRequest(component.componentName() + " " + i, null));
            ids.add(item.id());
        }
        return ids;
    }

    /** Random score between min and max for one column and enrollment. */
    private ScoreItem score(Long itemId, Long enrollmentId, int min, int max) {
        double value = min + random.nextDouble() * (max - min);
        return new ScoreItem(itemId, enrollmentId, BigDecimal.valueOf(Math.round(value * 4) / 4.0));
    }

    /** Demo feedback from a teacher and a student, with an admin reply and a resolved item. */
    private void seedFeedback(Long teacherId, Long studentId) {
        var bug = feedbackService.submit(teacherId, new SubmitFeedbackRequest(UserFeedback.Type.BUG_REPORT,
                "Không in được phiếu thu trên điện thoại", "Khi bấm In trên iPhone thì phiếu thu bị cắt mất phần QR.",
                "/app/tuition"), "Mozilla/5.0 (iPhone)");
        Long adminId = userRepository.findAll().stream().filter(u -> u.getRole() == UserRole.ADMIN)
                .findFirst().orElseThrow().getId();
        feedbackService.reply(adminId, bug.id(), "Cảm ơn cô đã báo lỗi, bọn mình đang kiểm tra và sẽ sửa trong tuần này.");
        feedbackService.submit(teacherId, new SubmitFeedbackRequest(UserFeedback.Type.FEATURE_REQUEST,
                "Muốn gửi phiếu học phí qua Zalo", "Phụ huynh chủ yếu dùng Zalo, mong có nút chia sẻ nhanh.", "/app/tuition"), null);
        var question = feedbackService.submit(userIdOf(studentId), new SubmitFeedbackRequest(UserFeedback.Type.QUESTION,
                "Làm sao đổi tên hiển thị?", "Em muốn đổi tên cho giống tên thật.", "/learn/profile"), null);
        feedbackService.update(adminId, question.id(), new UpdateFeedbackRequest(UserFeedback.Status.RESOLVED, "Đã hướng dẫn trong app"));
    }

    /** Current enrollment id of a student in a class. */
    private Long enrollmentId(Long classId, Long studentId) {
        return jdbc.sql("select id from classroom.class_enrollments where class_id = ? and student_id = ?")
                .params(classId, studentId).query(Long.class).single();
    }

    /** Id of a managed student by display name. */
    private Long managedStudentId(String displayName) {
        return jdbc.sql("select id from identity.students where display_name = ? and user_id is null")
                .param(displayName).query(Long.class).single();
    }

    /** Login account id of a student profile. */
    private Long userIdOf(Long studentId) {
        return studentRepository.findById(studentId).map(Student::getUserId).orElseThrow();
    }

    /** Weekly slot request from a weekday (1 = Monday) and HH:mm times. */
    private static WeeklySlotRequest slot(int day, String start, String end) {
        return new WeeklySlotRequest(day, LocalTime.parse(start), LocalTime.parse(end));
    }

    /** Class creation request with a monthly fee policy. */
    private static ClassRequest classRequest(String name, String subject, String grade, String publicDescription,
                                             int capacity, LocalDate startDate, boolean listed,
                                             List<WeeklySlotRequest> slots, TuitionPolicyRequest policy) {
        return new ClassRequest(name, subject, grade, null, publicDescription, capacity, "https://meet.google.com/abc-defg-hij",
                startDate, null, listed, listed, true, slots, policy);
    }
}
