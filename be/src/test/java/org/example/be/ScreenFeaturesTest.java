package org.example.be;

import jakarta.persistence.EntityManager;
import org.example.be.dto.administration.AdminDtos.AdminUserResponse;
import org.example.be.service.administration.AdminService;
import org.example.be.dto.assessment.AssessmentDtos.AttemptSessionResponse;
import org.example.be.dto.assessment.AssessmentDtos.BulkMoveRequest;
import org.example.be.dto.assessment.AssessmentDtos.PartitionRequest;
import org.example.be.dto.assessment.AssessmentDtos.ChoiceRequest;
import org.example.be.dto.assessment.AssessmentDtos.ExportToGradebookRequest;
import org.example.be.dto.assessment.AssessmentDtos.QuestionRequest;
import org.example.be.dto.assessment.AssessmentDtos.QuestionResponse;
import org.example.be.dto.assessment.AssessmentDtos.SaveAnswerRequest;
import org.example.be.dto.assessment.AssessmentDtos.TakeQuestion;
import org.example.be.dto.assessment.AssessmentDtos.TestDetailResponse;
import org.example.be.dto.assessment.AssessmentDtos.TestRequest;
import org.example.be.dto.assessment.AssessmentDtos.TestStatsResponse;
import org.example.be.dto.assessment.AssessmentDtos.TestSummaryResponse;
import org.example.be.dto.assessment.AssessmentDtos.TestQuestionItem;
import org.example.be.entity.assessment.Test;
import org.example.be.service.assessment.QuestionBankService;
import org.example.be.service.assessment.QuestionPartitionService;
import org.example.be.service.assessment.TestService;
import org.example.be.service.assessment.TestTakingService;
import org.example.be.auth.entity.AccountStatus;
import org.example.be.auth.entity.UserRole;
import org.example.be.dto.classroom.ClassroomDtos.AbsenceRequestResponse;
import org.example.be.dto.classroom.ClassroomDtos.AttendanceItem;
import org.example.be.dto.classroom.ClassroomDtos.AttendanceRowResponse;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.dto.classroom.ClassroomDtos.ClassRequest;
import org.example.be.dto.classroom.ClassroomDtos.ClassSummaryResponse;
import org.example.be.dto.classroom.ClassroomDtos.MarkAttendanceRequest;
import org.example.be.dto.classroom.ClassroomDtos.SessionResponse;
import org.example.be.dto.classroom.ClassroomDtos.UpdateSessionRequest;
import org.example.be.dto.classroom.ClassroomDtos.WeeklySlotRequest;
import org.example.be.entity.classroom.AbsenceRequest;
import org.example.be.entity.classroom.SessionAttendance;
import org.example.be.service.classroom.AbsenceRequestService;
import org.example.be.service.classroom.AttendanceStatsService;
import org.example.be.service.classroom.SessionService;
import org.example.be.exception.ApiException;
import org.example.be.entity.storage.StoredFile;
import org.example.be.dto.finance.FinanceDtos.GenerateInvoicesRequest;
import org.example.be.dto.finance.FinanceDtos.InvoiceResponse;
import org.example.be.dto.finance.FinanceDtos.InvoiceSummaryResponse;
import org.example.be.dto.finance.FinanceDtos.PaymentRequest;
import org.example.be.dto.finance.FinanceDtos.TuitionPolicyRequest;
import org.example.be.entity.finance.ClassTuitionPolicy;
import org.example.be.entity.finance.FeeModel;
import org.example.be.entity.finance.TuitionInvoice;
import org.example.be.entity.finance.TuitionInvoiceLine;
import org.example.be.entity.finance.TuitionPayment;
import org.example.be.service.finance.InvoiceService;
import org.example.be.service.finance.TuitionPolicyService;
import org.example.be.dto.grading.GradingDtos.ComponentRequest;
import org.example.be.dto.grading.GradingDtos.ComponentResponse;
import org.example.be.dto.grading.GradingDtos.GradeSettingsRequest;
import org.example.be.dto.grading.GradingDtos.GradebookResponse;
import org.example.be.dto.grading.GradingDtos.GradebookRow;
import org.example.be.dto.grading.GradingDtos.ItemRequest;
import org.example.be.dto.grading.GradingDtos.SaveScoresRequest;
import org.example.be.dto.grading.GradingDtos.ScoreItem;
import org.example.be.entity.grading.GradeComponent;
import org.example.be.service.grading.GradebookService;
import org.example.be.dto.material.MaterialDtos.FolderRequest;
import org.example.be.dto.material.MaterialDtos.MaterialResponse;
import org.example.be.dto.material.MaterialDtos.ShareRequest;
import org.example.be.dto.material.MaterialDtos.StorageUsageResponse;
import org.example.be.service.material.MaterialService;
import org.example.be.dto.portal.PortalDtos.StudentAttendanceResponse;
import org.example.be.dto.portal.PortalDtos.StudentSessionResponse;
import org.example.be.service.portal.StudentPortalService;
import org.example.be.dto.portfolio.PortfolioDtos.ConvertLeadRequest;
import org.example.be.dto.portfolio.PortfolioDtos.ExperienceRequest;
import org.example.be.dto.portfolio.PortfolioDtos.LeadRequest;
import org.example.be.dto.portfolio.PortfolioDtos.LeadResponse;
import org.example.be.dto.portfolio.PortfolioDtos.PublicTeacherPage;
import org.example.be.dto.portfolio.PortfolioDtos.TeacherProfileRequest;
import org.example.be.dto.portfolio.PortfolioDtos.TeacherProfileResponse;
import org.example.be.entity.portfolio.EnrollmentLead;
import org.example.be.service.portfolio.PortfolioService;
import org.example.be.service.portfolio.TeacherPageService;
import org.example.be.service.reporting.MonthlyReportJob;
import org.example.be.support.IntegrationTest;
import org.example.be.dto.user.StudentDtos.CreateStudentRequest;
import org.example.be.dto.user.StudentDtos.StudentFilter;
import org.example.be.dto.user.StudentDtos.StudentResponse;
import org.example.be.dto.user.StudentDtos.UpdateStudentRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Features added for the Stitch screens (V5 milestone, before the 2026-10-13 migration squash). */
class ScreenFeaturesTest extends IntegrationTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    @Autowired
    private SessionService sessionService;
    @Autowired
    private AttendanceStatsService attendanceStatsService;
    @Autowired
    private AbsenceRequestService absenceRequestService;
    @Autowired
    private StudentPortalService portalService;
    @Autowired
    private InvoiceService invoiceService;
    @Autowired
    private TuitionPolicyService policyService;
    @Autowired
    private QuestionBankService bankService;
    @Autowired
    private QuestionPartitionService partitionService;
    @Autowired
    private TestService testService;
    @Autowired
    private TestTakingService takingService;
    @Autowired
    private GradebookService gradebookService;
    @Autowired
    private MaterialService materialService;
    @Autowired
    private PortfolioService portfolioService;
    @Autowired
    private TeacherPageService pageService;
    @Autowired
    private AdminService adminService;
    @Autowired
    private MonthlyReportJob monthlyReportJob;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private JdbcClient jdbc;

    /**
     * Class and session rooms, session/tuition progress on the class list, attendance totals and alerts, absence
     * requests from student to teacher, and the student's own attendance history.
     */
    @org.junit.jupiter.api.Test
    void locationAttendanceStatsAlertsAndAbsenceRequests() {
        Long teacher = createTeacher("Giáo viên");
        LocalDate start = sixWeeksAgoMonday();
        ClassDetailResponse classroom = classroomService.createClass(teacher, new ClassRequest("Lý 11", "Vật lý", "Lớp 11",
                null, null, 20, null, start, null, true, true, true, mondayThursday(),
                new TuitionPolicyRequest(FeeModel.MONTHLY, 500_000L, null, false, false, 7, null), "Phòng 402"));
        assertThat(classroom.location()).isEqualTo("Phòng 402");
        Long[] student = createStudentAccount("Bình");
        enrollAccount(teacher, student[1], classroom.id(), start);
        Long enrollmentId = teacherStudentService.roster(teacher, classroom.id()).getFirst().enrollmentId();

        // three unexcused absences in one month, the other past sessions present
        List<SessionResponse> past = sessionService.classSessions(teacher, classroom.id()).stream()
                .filter(s -> s.endsAt().isBefore(Instant.now())).toList();
        Map<YearMonth, List<SessionResponse>> byMonth = past.stream()
                .collect(Collectors.groupingBy(s -> YearMonth.from(s.startsAt().atZone(ZONE))));
        YearMonth month = byMonth.entrySet().stream().filter(e -> e.getValue().size() >= 3).map(Map.Entry::getKey)
                .findFirst().orElseThrow();
        List<SessionResponse> absentSessions = byMonth.get(month).subList(0, 3);
        for (SessionResponse s : past) {
            SessionAttendance.Status status = absentSessions.contains(s) ? SessionAttendance.Status.ABSENT_UNEXCUSED
                    : SessionAttendance.Status.PRESENT;
            sessionService.markAttendance(teacher, s.id(), new MarkAttendanceRequest(List.of(new AttendanceItem(enrollmentId, status, null))));
        }
        entityManager.flush();

        ClassSummaryResponse summary = classroomService.listClasses(teacher).getFirst();
        assertThat(summary.location()).isEqualTo("Phòng 402");
        assertThat(summary.completedSessionCount()).isEqualTo(past.size());
        assertThat(summary.scheduledSessionCount()).isGreaterThan(past.size());

        SessionResponse future = sessionService.classSessions(teacher, classroom.id()).stream()
                .filter(s -> s.startsAt().isAfter(Instant.now())).findFirst().orElseThrow();
        assertThat(future.location()).isEqualTo("Phòng 402");
        assertThat(sessionService.updateSession(teacher, future.id(), new UpdateSessionRequest("Ôn tập", null, null, "Phòng 105"))
                .location()).isEqualTo("Phòng 105");

        var totals = attendanceStatsService.summary(teacher, month.atDay(1), month.atEndOfMonth(), classroom.id());
        assertThat(totals.absentUnexcused()).isEqualTo(3);
        assertThat(totals.markedCount()).isEqualTo(byMonth.get(month).size());
        assertThat(attendanceStatsService.alerts(teacher, month.atDay(1), 2))
                .singleElement().satisfies(a -> assertThat(a.absences()).isEqualTo(3));
        assertThat(attendanceStatsService.alerts(teacher, month.atDay(1), 3)).isEmpty();

        // absence request for the next session
        AbsenceRequestResponse request = absenceRequestService.create(student[0], future.id(), "Bị ốm");
        assertThat(request.status()).isEqualTo(AbsenceRequest.Status.PENDING);
        assertThatThrownBy(() -> absenceRequestService.create(student[0], future.id(), "Lần nữa")).isInstanceOf(ApiException.class);
        Long[] other = createStudentAccount("Người khác");
        assertThatThrownBy(() -> absenceRequestService.cancel(other[0], request.id())).isInstanceOf(ApiException.class);
        assertThat(absenceRequestService.forTeacher(teacher, false)).extracting(AbsenceRequestResponse::id).containsExactly(request.id());
        AttendanceRowResponse row = sessionService.attendance(teacher, future.id()).getFirst();
        assertThat(row.absenceRequest().status()).isEqualTo(AbsenceRequest.Status.PENDING);

        assertThat(absenceRequestService.review(teacher, request.id(), true, "Nghỉ ngơi nhé").status())
                .isEqualTo(AbsenceRequest.Status.APPROVED);
        assertThat(absenceRequestService.forTeacher(teacher, false)).isEmpty();
        assertThatThrownBy(() -> absenceRequestService.review(teacher, request.id(), false, null)).isInstanceOf(ApiException.class);
        entityManager.flush();
        StudentSessionResponse mySession = portalService.sessions(student[0], future.startsAt().minusSeconds(1),
                future.endsAt()).stream().filter(s -> s.id().equals(future.id())).findFirst().orElseThrow();
        assertThat(mySession.absenceRequestStatus()).isEqualTo(AbsenceRequest.Status.APPROVED);
        assertThat(mySession.location()).isEqualTo("Phòng 105");

        StudentAttendanceResponse mine = portalService.attendance(student[0], null);
        assertThat(mine.absentUnexcused()).isEqualTo(3);
        assertThat(mine.history()).hasSize(past.size());
    }

    /** Student codes, guardian contact, metrics with filters, the summary cards and the Excel export. */
    @org.junit.jupiter.api.Test
    void studentCodesGuardianContactMetricsAndFilters() throws IOException {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = createClass(teacher, "Toán 8", FeeModel.MONTHLY, 400_000, LocalDate.now().withDayOfMonth(1));
        StudentResponse good = teacherStudentService.createStudent(teacher, new CreateStudentRequest("Giỏi", null, null,
                classroom.id(), true, null, "Mẹ Lan", "0912 345 678", null));
        StudentResponse weak = teacherStudentService.createStudent(teacher, new CreateStudentRequest("Cần hỗ trợ", null, null,
                classroom.id(), true, null, null, null, null));
        assertThat(good.studentCode()).isEqualTo("HV-0001");
        assertThat(weak.studentCode()).isEqualTo("HV-0002");
        assertThat(good.guardianName()).isEqualTo("Mẹ Lan");
        assertThatThrownBy(() -> teacherStudentService.createStudent(teacher, new CreateStudentRequest("Trùng mã", null, null,
                null, true, null, null, null, "hv-0001"))).isInstanceOf(ApiException.class);

        // the old 6-field update keeps code and guardian contact; an empty string clears a field
        teacherStudentService.updateStudent(teacher, good.id(), new UpdateStudentRequest("Giỏi", null, null, null, false, "Ghi chú"));
        assertThat(teacherStudentService.getStudent(teacher, good.id()).studentCode()).isEqualTo("HV-0001");
        StudentResponse cleared = teacherStudentService.updateStudent(teacher, good.id(), new UpdateStudentRequest("Giỏi", null,
                null, null, false, "Ghi chú", null, "", null));
        assertThat(cleared.guardianName()).isNull();
        assertThat(cleared.guardianPhone()).isEqualTo("0912 345 678");

        ComponentResponse component = gradebookService.createComponent(teacher, classroom.id(),
                new ComponentRequest("Kiểm tra", new BigDecimal("100"), null, 0));
        Long itemId = component.items().getFirst().id();
        Map<Long, Long> enrollments = teacherStudentService.roster(teacher, classroom.id()).stream()
                .collect(Collectors.toMap(r -> r.studentId(), r -> r.enrollmentId()));
        gradebookService.saveScores(teacher, classroom.id(), new SaveScoresRequest(List.of(
                new ScoreItem(itemId, enrollments.get(good.id()), new BigDecimal("9")),
                new ScoreItem(itemId, enrollments.get(weak.id()), new BigDecimal("5")))));
        InvoiceResponse invoice = invoiceService.generate(teacher, new GenerateInvoicesRequest(classroom.id(),
                LocalDate.now().withDayOfMonth(1), LocalDate.now())).invoices().stream()
                .filter(i -> i.studentId().equals(weak.id())).findFirst().orElseThrow();
        invoiceService.issue(teacher, invoice.id());
        entityManager.flush();

        assertThat(teacherStudentService.listStudents(teacher, new StudentFilter(null, "GOOD", null, null)))
                .extracting(StudentResponse::id).containsExactly(good.id());
        assertThat(teacherStudentService.listStudents(teacher, new StudentFilter(null, "NEEDS_SUPPORT", null, null)))
                .extracting(StudentResponse::id).containsExactly(weak.id());
        assertThat(teacherStudentService.listStudents(teacher, new StudentFilter(null, null, "UNPAID", null)))
                .extracting(StudentResponse::id).containsExactly(weak.id());
        assertThat(teacherStudentService.listStudents(teacher, new StudentFilter(classroom.id(), null, null, "0912")))
                .extracting(StudentResponse::id).containsExactly(good.id());
        assertThat(teacherStudentService.getStudent(teacher, good.id()).metrics().averageScore()).isEqualByComparingTo("9");

        var summary = teacherStudentService.summary(teacher);
        assertThat(summary.activeStudents()).isEqualTo(2);
        assertThat(summary.goodStudents()).isEqualTo(1);
        assertThat(summary.unpaidStudents()).isEqualTo(1);
        assertThat(summary.totalUnpaid()).isEqualTo(400_000);
        assertThat(teacherStudentService.exportExcel(teacher, StudentFilter.none())).startsWith('P', 'K');
    }

    /** Early-payment discount frozen at issue and applied when the rest is paid in time; month summary; policy copy. */
    @org.junit.jupiter.api.Test
    void earlyPaymentDiscountMonthSummaryAndPolicyCopy() {
        Long teacher = createTeacher("Giáo viên");
        LocalDate first = LocalDate.now(ZONE).withDayOfMonth(1);
        ClassDetailResponse classroom = classroomService.createClass(teacher, new ClassRequest("Anh 6", "Tiếng Anh", "Lớp 6",
                null, null, 20, null, first, null, true, true, true, mondayThursday(),
                new TuitionPolicyRequest(FeeModel.MONTHLY, 1_000_000L, null, false, false, 7, null,
                        ClassTuitionPolicy.DiscountType.PERCENTAGE, 10L, 5)));
        assertThat(classroom.tuitionPolicy().earlyDiscountValue()).isEqualTo(10L);
        createManagedStudent(teacher, "An", classroom.id());
        createManagedStudent(teacher, "Bảo", classroom.id());
        List<InvoiceResponse> drafts = invoiceService.generate(teacher, new GenerateInvoicesRequest(classroom.id(), first,
                first.plusMonths(1).minusDays(1))).invoices();
        assertThat(drafts).hasSize(2);
        InvoiceResponse a = invoiceService.issue(teacher, drafts.get(0).id());
        InvoiceResponse b = invoiceService.issue(teacher, drafts.get(1).id());
        assertThat(a.earlyDiscountAmount()).isEqualTo(100_000);
        assertThat(a.earlyDiscountUntil()).isEqualTo(LocalDate.now(ZONE).plusDays(5));
        assertThat(a.earlyPayableAmount()).isEqualTo(900_000);

        // paying the discounted amount in time settles the invoice
        InvoiceResponse paidA = invoiceService.recordPayment(teacher, a.id(), new PaymentRequest(900_000L, null,
                TuitionPayment.Method.BANK_TRANSFER, "MB123", null));
        assertThat(paidA.status()).isEqualTo(TuitionInvoice.Status.PAID);
        assertThat(paidA.totalAmount()).isEqualTo(900_000);
        assertThat(paidA.lines()).anyMatch(l -> l.lineType() == TuitionInvoiceLine.Type.DISCOUNT && l.lineAmount() == -100_000);
        // two payments: the second leaves only 100k open, inside the discount
        InvoiceResponse partB = invoiceService.recordPayment(teacher, b.id(), new PaymentRequest(500_000L, null,
                TuitionPayment.Method.CASH, null, null));
        assertThat(partB.status()).isEqualTo(TuitionInvoice.Status.PARTIALLY_PAID);
        InvoiceResponse paidB = invoiceService.recordPayment(teacher, b.id(), new PaymentRequest(400_000L, null,
                TuitionPayment.Method.CASH, null, null));
        assertThat(paidB.status()).isEqualTo(TuitionInvoice.Status.PAID);
        assertThat(paidB.remainingAmount()).isZero();

        InvoiceSummaryResponse summary = invoiceService.summary(teacher, classroom.id(), LocalDate.now(ZONE));
        assertThat(summary.invoiceCount()).isEqualTo(2);
        assertThat(summary.billedAmount()).isEqualTo(1_800_000);
        assertThat(summary.receivedAmount()).isEqualTo(1_800_000);
        assertThat(summary.collectedPercent()).isEqualTo(100);
        assertThat(invoiceService.search(teacher, classroom.id(), null, null, first.minusMonths(2))).isEmpty();

        ClassDetailResponse other = createClass(teacher, "Anh 7", FeeModel.PER_SESSION, 100_000, first);
        var copied = policyService.copyPolicy(teacher, other.id(), classroom.id());
        assertThat(copied.feeModel()).isEqualTo(FeeModel.MONTHLY);
        assertThat(copied.earlyDiscountType()).isEqualTo(ClassTuitionPolicy.DiscountType.PERCENTAGE);
        assertThat(copied.earlyDiscountDays()).isEqualTo(5);
    }

    /**
     * One test for two classes with shuffling, LATEST score policy and answers shown after closing; summaries, stats,
     * overview, attempt export, question usage, grade level / source filters and bulk move to a partition.
     */
    @org.junit.jupiter.api.Test
    void multiClassShuffledTestWithLatestPolicyAndAnswersAfterClose() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classA = createClass(teacher, "12A1", FeeModel.MONTHLY, 1, LocalDate.now());
        ClassDetailResponse classB = createClass(teacher, "12A2", FeeModel.MONTHLY, 1, LocalDate.now());
        Long[] s1 = createStudentAccount("Học viên A");
        Long[] s2 = createStudentAccount("Học viên B");
        enrollAccount(teacher, s1[1], classA.id());
        enrollAccount(teacher, s2[1], classB.id());

        List<QuestionResponse> questions = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            questions.add(bankService.create(teacher, new QuestionRequest(null, "Câu " + i, 2, null,
                    List.of(new ChoiceRequest("Đúng", true), new ChoiceRequest("Sai", false), new ChoiceRequest("Không biết", false)),
                    "Lớp 12", "Đề minh họa BGD 2025")));
        }
        bankService.create(teacher, new QuestionRequest(null, "Câu lớp 10", 1, null,
                List.of(new ChoiceRequest("A", true), new ChoiceRequest("B", false)), null, null));
        TestDetailResponse test = testService.saveTest(teacher, null, new TestRequest("Đề 45 phút", null, classA.id(), 45, null, null,
                true, 2, Test.ResultVisibility.AFTER_CLOSE, List.of(classA.id(), classB.id()), true, true, Test.ScorePolicy.LATEST,
                questions.stream().map(q -> new TestQuestionItem(q.id(), new BigDecimal("2.5"))).toList(), null, true));
        Long testId = test.summary().id();

        assertThat(takingService.studentTests(s1[0])).extracting("testId").containsExactly(testId);
        assertThat(takingService.studentTests(s2[0])).extracting("testId").containsExactly(testId);

        // attempt 1: all correct; the order is stable across reloads
        AttemptSessionResponse first = takingService.startForStudent(s1[0], testId);
        List<Long> order = first.questions().stream().map(TakeQuestion::testQuestionId).toList();
        assertThat(takingService.session(first.attemptToken()).questions()).extracting(TakeQuestion::testQuestionId)
                .containsExactlyElementsOf(order);
        answerAll(first, "Đúng");
        var result1 = takingService.submit(first.attemptToken());
        assertThat(result1.scoreOutOf10()).isEqualByComparingTo("10");
        assertThat(result1.questions()).isEmpty(); // answers only after closing
        // attempt 2: all wrong, the latest one counts
        AttemptSessionResponse second = takingService.startForStudent(s1[0], testId);
        answerAll(second, "Sai");
        takingService.submit(second.attemptToken());

        testService.setStatus(teacher, testId, Test.Status.CLOSED);
        assertThat(takingService.result(first.attemptToken()).questions()).hasSize(4);

        ComponentResponse component = gradebookService.createComponent(teacher, classA.id(),
                new ComponentRequest("Giữa kỳ", new BigDecimal("100"), null, 0));
        assertThat(testService.exportToGradebook(teacher, testId, new ExportToGradebookRequest(component.id(), null, null))
                .exportedScores()).isEqualTo(1);
        assertThat(gradebookService.gradebook(teacher, classA.id()).rows().getFirst().finalScore()).isEqualByComparingTo("0");
        entityManager.flush();

        TestSummaryResponse summary = testService.tests(teacher).getFirst();
        assertThat(summary.classIds()).containsExactlyInAnyOrder(classA.id(), classB.id());
        assertThat(summary.classNames()).containsExactlyInAnyOrder("12A1", "12A2");
        assertThat(summary.questionCount()).isEqualTo(4);
        assertThat(summary.missingAnswerCount()).isZero();
        assertThat(summary.assignedStudentCount()).isEqualTo(2);
        assertThat(summary.submittedStudentCount()).isEqualTo(1);
        TestStatsResponse stats = testService.stats(teacher, testId);
        assertThat(stats.scoreDistribution()).hasSize(10);
        assertThat(stats.scoreDistribution().get(0)).isEqualTo(1);
        assertThat(stats.scoreDistribution().get(9)).isEqualTo(1);
        assertThat(stats.completionPercent()).isEqualTo(50);
        assertThat(testService.overview(teacher).closedTests()).isEqualTo(1);
        assertThat(testService.attempts(teacher, testId)).allMatch(a -> a.durationSeconds() != null);
        assertThat(testService.exportAttempts(teacher, testId)).startsWith('P', 'K');

        List<QuestionResponse> grade12 = bankService.questions(teacher,
                new QuestionBankService.QuestionFilter(null, true, false, false, null, null, "Lớp 12", "bgd"));
        assertThat(grade12).hasSize(4);
        assertThat(grade12.getFirst().usage().testCount()).isEqualTo(1);
        assertThat(grade12.getFirst().usage().answeredCount()).isEqualTo(2);
        assertThat(grade12.getFirst().usage().correctPercent()).isEqualTo(50);
        Long partition = partitionService.save(teacher, null, new PartitionRequest("Tích phân", null, null, null)).id();
        assertThat(bankService.bulkMove(teacher, new BulkMoveRequest(Set.of(questions.get(0).id(), questions.get(1).id()), partition)))
                .allMatch(q -> partition.equals(q.partitionId()));
    }

    /** Attendance component, drop-lowest, rounding and passing score (Java and database views agree), copy and export. */
    @org.junit.jupiter.api.Test
    void gradebookAttendanceComponentDropLowestRoundingCopyAndExport() {
        Long teacher = createTeacher("Giáo viên");
        LocalDate start = sixWeeksAgoMonday();
        ClassDetailResponse classroom = createClass(teacher, "Hóa 10", FeeModel.MONTHLY, 1, start);
        Long s1 = createManagedStudent(teacher, "Một", classroom.id());
        Long s2 = createManagedStudent(teacher, "Hai", classroom.id());
        Map<Long, Long> enrollments = teacherStudentService.roster(teacher, classroom.id()).stream()
                .collect(Collectors.toMap(r -> r.studentId(), r -> r.enrollmentId()));
        // the roster enrollments start today, so mark attendance on sessions they can attend: rewind enrolled_on
        jdbc.sql("update classroom.class_enrollments set enrolled_on = ? where class_id = ?").params(start, classroom.id()).update();
        List<SessionResponse> past = sessionService.classSessions(teacher, classroom.id()).stream()
                .filter(s -> s.endsAt().isBefore(Instant.now())).limit(4).toList();
        List<SessionAttendance.Status> twoStatuses = List.of(SessionAttendance.Status.PRESENT, SessionAttendance.Status.LATE,
                SessionAttendance.Status.ABSENT_UNEXCUSED, SessionAttendance.Status.ABSENT_EXCUSED);
        for (int i = 0; i < 4; i++) {
            sessionService.markAttendance(teacher, past.get(i).id(), new MarkAttendanceRequest(List.of(
                    new AttendanceItem(enrollments.get(s1), SessionAttendance.Status.PRESENT, null),
                    new AttendanceItem(enrollments.get(s2), twoStatuses.get(i), null))));
        }

        ComponentResponse attendance = gradebookService.createComponent(teacher, classroom.id(), new ComponentRequest("Chuyên cần",
                new BigDecimal("20"), null, 0, GradeComponent.SourceType.ATTENDANCE, false));
        assertThat(attendance.items()).isEmpty();
        assertThatThrownBy(() -> gradebookService.addItem(teacher, attendance.id(), new ItemRequest("Cột", null)))
                .isInstanceOf(ApiException.class);
        ComponentResponse tests = gradebookService.createComponent(teacher, classroom.id(), new ComponentRequest("Kiểm tra",
                new BigDecimal("80"), null, 1, null, true));
        Long item1 = tests.items().getFirst().id();
        Long item2 = gradebookService.addItem(teacher, tests.id(), new ItemRequest("Kiểm tra 2", null)).id();
        Long item3 = gradebookService.addItem(teacher, tests.id(), new ItemRequest("Kiểm tra 3", null)).id();
        gradebookService.saveScores(teacher, classroom.id(), new SaveScoresRequest(List.of(
                new ScoreItem(item1, enrollments.get(s1), new BigDecimal("4")), new ScoreItem(item2, enrollments.get(s1), new BigDecimal("8")),
                new ScoreItem(item3, enrollments.get(s1), new BigDecimal("10")), new ScoreItem(item1, enrollments.get(s2), new BigDecimal("6")),
                new ScoreItem(item2, enrollments.get(s2), new BigDecimal("7")), new ScoreItem(item3, enrollments.get(s2), new BigDecimal("8")))));
        GradebookResponse book = gradebookService.updateSettings(teacher, classroom.id(), new GradeSettingsRequest(1, new BigDecimal("8")));

        Map<Long, GradebookRow> rows = book.rows().stream().collect(Collectors.toMap(GradebookRow::studentId, r -> r));
        // s1: attendance 10, tests (8 + 10) / 2 = 9 → 10 * 0.2 + 9 * 0.8 = 9.2
        assertThat(rows.get(s1).componentAverages().get(tests.id())).isEqualByComparingTo("9");
        assertThat(rows.get(s1).finalScore()).isEqualByComparingTo("9.2");
        assertThat(rows.get(s1).passed()).isTrue();
        // s2: attendance 10 * 2/3 (excused not counted), tests (7 + 8) / 2 = 7.5 → 1.333 + 6 = 7.3
        assertThat(rows.get(s2).componentAverages().get(attendance.id())).isEqualByComparingTo("6.67");
        assertThat(rows.get(s2).finalScore()).isEqualByComparingTo("7.3");
        assertThat(rows.get(s2).passed()).isFalse();
        entityManager.flush();
        BigDecimal viewScore = jdbc.sql("select final_score from learning.enrollment_final_grades_view where enrollment_id = ?")
                .param(enrollments.get(s2)).query(BigDecimal.class).single();
        assertThat(viewScore).isEqualByComparingTo("7.3");

        ClassDetailResponse copy = createClass(teacher, "Hóa 10B", FeeModel.MONTHLY, 1, LocalDate.now());
        GradebookResponse copied = gradebookService.copyStructure(teacher, copy.id(), classroom.id());
        assertThat(copied.components()).hasSize(2);
        assertThat(copied.components().get(1).items()).hasSize(3);
        assertThat(copied.components().get(1).dropLowest()).isTrue();
        assertThat(copied.decimalPlaces()).isEqualTo(1);
        assertThatThrownBy(() -> gradebookService.copyStructure(teacher, copy.id(), classroom.id())).isInstanceOf(ApiException.class);
        assertThat(gradebookService.exportExcel(teacher, classroom.id())).startsWith('P', 'K');
    }

    /** Folder zip with sub-folder paths, storage split by type, and student view/download counters. */
    @org.junit.jupiter.api.Test
    void materialZipStorageSplitAndCounters() throws IOException {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = createClass(teacher, "Văn 9", FeeModel.MONTHLY, 1, LocalDate.now());
        Long[] student = createStudentAccount("Chi");
        enrollAccount(teacher, student[1], classroom.id());
        Long root = materialService.saveFolder(teacher, null, new FolderRequest("Văn", null)).id();
        Long child = materialService.saveFolder(teacher, null, new FolderRequest("Đề", root)).id();
        MaterialResponse text = materialService.upload(teacher, root, "Bài giảng", null, "bai-giang.txt", "text/plain",
                "Nội dung".getBytes());
        materialService.upload(teacher, child, "Ảnh đề", null, "de.png", "image/png", new byte[]{(byte) 0x89, 'P', 'N', 'G', 1, 2, 3});

        Set<String> entries = new java.util.HashSet<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(materialService.zipFolder(teacher, root).content()))) {
            for (ZipEntry e = zip.getNextEntry(); e != null; e = zip.getNextEntry()) {
                entries.add(e.getName());
            }
        }
        assertThat(entries).containsExactlyInAnyOrder("bai-giang.txt", "Đề/de.png");
        entityManager.flush();
        StorageUsageResponse usage = materialService.storageUsage(teacher);
        assertThat(usage.documentBytes()).isEqualTo("Nội dung".getBytes().length);
        assertThat(usage.imageBytes()).isEqualTo(7);

        materialService.share(teacher, text.id(), new ShareRequest(Set.of(classroom.id()), Set.of()));
        entityManager.flush();
        materialService.fileForStudent(student[0], text.id());
        materialService.recordStudentAccess(text.id(), false);
        Integer downloads = jdbc.sql("select download_count from learning.materials where id = ?").param(text.id())
                .query(Integer.class).single();
        assertThat(downloads).isEqualTo(1);
    }

    /** Portfolio extras, experiences, avatar on the public page, and converting an enquiry into a student. */
    @org.junit.jupiter.api.Test
    void portfolioProfileImagesExperiencesAndLeadConversion() {
        Long teacher = createTeacher("Giáo viên Hoa");
        ClassDetailResponse classroom = createClass(teacher, "Toán 12", FeeModel.MONTHLY, 1_800_000, LocalDate.now());
        String slug = portfolioService.profile(teacher).publicSlug();
        TeacherProfileResponse profile = portfolioService.updateProfile(teacher, new TeacherProfileRequest("Giáo viên Hoa", "0988123456",
                slug, "Luyện thi", "Giới thiệu", true, "Cô", "Học là vui", 9, "https://facebook.com/hoa", "", null, "PURPLE"));
        assertThat(profile.slogan()).isEqualTo("Học là vui");
        assertThat(profile.themeColor()).isEqualTo("PURPLE");
        // the original 6-field request keeps the extras
        portfolioService.updateProfile(teacher, new TeacherProfileRequest("Giáo viên Hoa", "0988123456", slug, "Luyện thi", "Giới thiệu", true));
        assertThat(portfolioService.profile(teacher).honorific()).isEqualTo("Cô");

        var experience = pageService.saveExperience(teacher, null, new ExperienceRequest("Thạc sĩ Toán", "ĐHSP Hà Nội", 2016, 2018, null, null));
        pageService.saveExperience(teacher, experience.id(), new ExperienceRequest("Thạc sĩ Sư phạm Toán", "ĐHSP Hà Nội", 2016, 2018, null, 0));
        assertThatThrownBy(() -> pageService.saveExperience(teacher, null, new ExperienceRequest("Sai năm", null, 2020, 2019, null, null)))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> pageService.uploadImage(teacher, StoredFile.Purpose.TEACHER_AVATAR, "a.txt", "text/plain", new byte[]{1}))
                .isInstanceOf(ApiException.class);
        pageService.uploadImage(teacher, StoredFile.Purpose.TEACHER_AVATAR, "a.png", "image/png", new byte[]{1, 2, 3});
        entityManager.flush();

        PublicTeacherPage page = portfolioService.publicPage(slug);
        assertThat(page.hasAvatar()).isTrue();
        assertThat(page.hasCover()).isFalse();
        assertThat(page.slogan()).isEqualTo("Học là vui");
        assertThat(page.yearsOfExperience()).isEqualTo(9);
        assertThat(page.experiences()).singleElement().satisfies(e -> assertThat(e.title()).isEqualTo("Thạc sĩ Sư phạm Toán"));
        assertThat(pageService.publicImage(slug, StoredFile.Purpose.TEACHER_AVATAR)).isNotNull();
        pageService.deleteImage(teacher, StoredFile.Purpose.TEACHER_AVATAR);
        assertThat(pageService.teacherImage(teacher, StoredFile.Purpose.TEACHER_AVATAR)).isNull();

        portfolioService.submitLead(slug, new LeadRequest("Chị Mai", "Nguyễn Minh Đạt", "0912889921", null, "Muốn học 9+",
                classroom.id()));
        assertThat(portfolioService.leads(teacher, null, EnrollmentLead.Status.NEW, "minh đạt")).hasSize(1);
        LeadResponse lead = portfolioService.leads(teacher).getFirst();
        LeadResponse converted = portfolioService.convertLead(teacher, lead.id(), new ConvertLeadRequest(null, null));
        assertThat(converted.status()).isEqualTo(EnrollmentLead.Status.ENROLLED);
        StudentResponse student = teacherStudentService.getStudent(teacher, converted.convertedStudentId());
        assertThat(student.displayName()).isEqualTo("Nguyễn Minh Đạt");
        assertThat(student.guardianName()).isEqualTo("Chị Mai");
        assertThat(student.guardianPhone()).isEqualTo("0912889921");
        assertThat(student.classes()).extracting("classId").containsExactly(classroom.id());
        assertThatThrownBy(() -> portfolioService.convertLead(teacher, lead.id(), new ConvertLeadRequest(null, null)))
                .isInstanceOf(ApiException.class);
        assertThat(portfolioService.leadSummary(teacher).conversionPercent()).isEqualTo(100);
        assertThat(portfolioService.exportLeads(teacher, null, null, null)).startsWith('P', 'K');
    }

    /** Admin user filters (plan, status, keyword), the 6-month overview, and monthly report drafts prepared by the job. */
    @org.junit.jupiter.api.Test
    void adminFiltersOverviewAndMonthlyReportDrafts() {
        Long teacher = createTeacher("Thầy Quang Lọc");
        LocalDate lastMonth = LocalDate.now(ZONE).minusMonths(1).withDayOfMonth(1);
        ClassDetailResponse classroom = createClass(teacher, "Sinh 9", FeeModel.MONTHLY, 1, lastMonth);
        Long[] student = createStudentAccount("Dương");
        enrollAccount(teacher, student[1], classroom.id(), lastMonth);
        entityManager.flush();

        List<AdminUserResponse> found = adminService.users(UserRole.TEACHER, AccountStatus.ACTIVE, "FREE", "quang lọc", 0, 20).content();
        assertThat(found).extracting(AdminUserResponse::id).containsExactly(teacher);
        assertThat(found.getFirst().planCode()).isEqualTo("FREE");
        assertThat(adminService.users(UserRole.TEACHER, AccountStatus.LOCKED, null, "quang lọc", 0, 20).content()).isEmpty();
        assertThat(adminService.users(UserRole.TEACHER, null, "PRO", "quang lọc", 0, 20).content()).isEmpty();
        assertThat(adminService.overview().revenueLast6Months()).hasSize(6);
        assertThat(adminService.exportUsers(jdbc.sql("select id from identity.users where role = 'ADMIN'").query(Long.class).single(),
                null, null, null, "quang lọc")).startsWith('P', 'K');

        assertThat(monthlyReportJob.prepareDrafts(lastMonth)).isGreaterThanOrEqualTo(1);
        Long notices = jdbc.sql("select count(*) from platform.in_app_notifications where recipient_user_id = ? and notification_type = 'MONTHLY_REPORTS_DRAFTED'")
                .param(teacher).query(Long.class).single();
        assertThat(notices).isEqualTo(1);
    }

    // ----- helpers -----

    /** Monday six weeks ago, so a class started then has past sessions in at least one full month. */
    private static LocalDate sixWeeksAgoMonday() {
        return LocalDate.now(ZONE).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(6);
    }

    /** Monday and Thursday 18:00–19:30. */
    private static List<WeeklySlotRequest> mondayThursday() {
        return List.of(new WeeklySlotRequest(1, LocalTime.of(18, 0), LocalTime.of(19, 30)),
                new WeeklySlotRequest(4, LocalTime.of(18, 0), LocalTime.of(19, 30)));
    }

    /** Answers every question of the attempt with the choice of the given text. */
    private void answerAll(AttemptSessionResponse session, String choiceText) {
        for (TakeQuestion q : session.questions()) {
            Long choice = q.choices().stream().filter(c -> c.content().equals(choiceText)).findFirst().orElseThrow().id();
            takingService.saveAnswer(session.attemptToken(), new SaveAnswerRequest(q.testQuestionId(), choice));
        }
    }

    /** Builds a public lead JSON body; null values are written as JSON null. */
    private static String leadBody(String contactName, String phone, String email, Long classId) {
        return "{\"contactName\":\"" + contactName + "\""
                + ",\"phoneNumber\":" + (phone == null ? "null" : "\"" + phone + "\"")
                + ",\"email\":" + (email == null ? "null" : "\"" + email + "\"")
                + ",\"classId\":" + (classId == null ? "null" : classId) + "}";
    }

    /** Makes the teacher's public page visible and returns its slug. */
    private String publicSlug(Long teacher, String name) {
        String slug = portfolioService.profile(teacher).publicSlug();
        portfolioService.updateProfile(teacher, new TeacherProfileRequest(name, "0988123456", slug, "Luyện thi", "Giới thiệu", true));
        entityManager.flush();
        return slug;
    }

    /** Stored phone number of the enquiry with the given contact name. */
    private String storedPhone(String contactName) {
        entityManager.flush();
        return jdbc.sql("select phone_number from classroom.enrollment_leads where contact_name = ?")
                .param(contactName).query(String.class).single();
    }

    /** A phone with dots and spaces is accepted and stored as plain digits. */
    @org.junit.jupiter.api.Test
    void leadPhoneWithDotsIsStoredDigitsOnly() throws Exception {
        Long teacher = createTeacher("GV SĐT chấm");
        String slug = publicSlug(teacher, "GV SĐT chấm");
        mockMvc.perform(post("/api/v1/public/teachers/{slug}/leads", slug).contentType(MediaType.APPLICATION_JSON)
                        .content(leadBody("Lead Chấm", "0912.345.678", null, null)))
                .andExpect(status().isOk());
        assertThat(storedPhone("Lead Chấm")).isEqualTo("0912345678");
    }

    /** A phone with brackets, dashes and +84 keeps the leading plus and is stored normalised. */
    @org.junit.jupiter.api.Test
    void leadPhoneWithCountryCodeIsNormalised() throws Exception {
        Long teacher = createTeacher("GV SĐT +84");
        String slug = publicSlug(teacher, "GV SĐT +84");
        mockMvc.perform(post("/api/v1/public/teachers/{slug}/leads", slug).contentType(MediaType.APPLICATION_JSON)
                        .content(leadBody("Lead Quốc Tế", "(+84) 912-345-678", null, null)))
                .andExpect(status().isOk());
        assertThat(storedPhone("Lead Quốc Tế")).isEqualTo("+84912345678");
    }

    /** A phone containing letters is rejected by Bean Validation with a field error. */
    @org.junit.jupiter.api.Test
    void leadPhoneWithLettersIsRejected() throws Exception {
        Long teacher = createTeacher("GV SĐT chữ");
        String slug = publicSlug(teacher, "GV SĐT chữ");
        mockMvc.perform(post("/api/v1/public/teachers/{slug}/leads", slug).contentType(MediaType.APPLICATION_JSON)
                        .content(leadBody("Lead Chữ", "0912 abc 678", null, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.phoneNumber").exists());
    }

    /** A phone shorter than 8 characters is rejected by Bean Validation. */
    @org.junit.jupiter.api.Test
    void leadPhoneTooShortIsRejected() throws Exception {
        Long teacher = createTeacher("GV SĐT ngắn");
        String slug = publicSlug(teacher, "GV SĐT ngắn");
        mockMvc.perform(post("/api/v1/public/teachers/{slug}/leads", slug).contentType(MediaType.APPLICATION_JSON)
                        .content(leadBody("Lead Ngắn", "0912", null, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.phoneNumber").exists());
    }

    /** A phone that passes the regex but has fewer than 8 digits after normalisation is rejected by the service. */
    @org.junit.jupiter.api.Test
    void leadPhoneWithFewDigitsAfterNormalisationIsRejected() throws Exception {
        Long teacher = createTeacher("GV SĐT ít số");
        String slug = publicSlug(teacher, "GV SĐT ít số");
        mockMvc.perform(post("/api/v1/public/teachers/{slug}/leads", slug).contentType(MediaType.APPLICATION_JSON)
                        .content(leadBody("Lead Ít Số", "+84 12-34", null, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Số điện thoại không hợp lệ"));
    }

    /** A phone made only of separators, with no email, is rejected with the phone-or-email message. */
    @org.junit.jupiter.api.Test
    void leadWithoutDigitsAndWithoutEmailIsRejected() throws Exception {
        Long teacher = createTeacher("GV không liên hệ");
        String slug = publicSlug(teacher, "GV không liên hệ");
        mockMvc.perform(post("/api/v1/public/teachers/{slug}/leads", slug).contentType(MediaType.APPLICATION_JSON)
                        .content(leadBody("Lead Trống", "((((....))))", null, null)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Vui lòng để lại số điện thoại hoặc email"));
    }

    /** A lead without a class id is stored with a null class id; the service never assigns a class itself. */
    @org.junit.jupiter.api.Test
    void leadWithoutClassIdStoresNullClass() throws Exception {
        Long teacher = createTeacher("GV không lớp");
        String slug = publicSlug(teacher, "GV không lớp");
        mockMvc.perform(post("/api/v1/public/teachers/{slug}/leads", slug).contentType(MediaType.APPLICATION_JSON)
                        .content(leadBody("Lead Không Lớp", "0912345678", null, null)))
                .andExpect(status().isOk());
        entityManager.flush();
        Long withClass = jdbc.sql("select count(*) from classroom.enrollment_leads where contact_name = ? and class_id is not null")
                .param("Lead Không Lớp").query(Long.class).single();
        assertThat(withClass).isZero();
    }

    /** A lead sent to teacher A with a class listed only by teacher B is stored without that class, and B never sees it. */
    @org.junit.jupiter.api.Test
    void leadCannotAttachAnotherTeachersClass() throws Exception {
        Long teacherA = createTeacher("GV A lead");
        String slugA = publicSlug(teacherA, "GV A lead");
        Long teacherB = createTeacher("GV B lead");
        publicSlug(teacherB, "GV B lead");
        ClassDetailResponse classOfB = createClass(teacherB, "Lớp công khai B", FeeModel.MONTHLY, 1_000_000, LocalDate.now());
        jdbc.sql("update classroom.classes set is_listed_publicly = true where id = ?").param(classOfB.id()).update();
        entityManager.flush();

        mockMvc.perform(post("/api/v1/public/teachers/{slug}/leads", slugA).contentType(MediaType.APPLICATION_JSON)
                        .content(leadBody("Lead Lạc Lớp", "0912345678", null, classOfB.id())))
                .andExpect(status().isOk());
        entityManager.flush();
        List<Long> withClass = jdbc.sql("select count(*) from classroom.enrollment_leads where contact_name = ? and class_id is not null")
                .param("Lead Lạc Lớp").query(Long.class).list();
        assertThat(withClass).containsOnly(0L);
        mockMvc.perform(get("/api/v1/teacher/leads").header("Authorization", bearer(teacherB, UserRole.TEACHER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    /** An unknown public slug returns 404 with a ProblemDetail. */
    @org.junit.jupiter.api.Test
    void leadToUnknownSlugIsNotFound() throws Exception {
        mockMvc.perform(post("/api/v1/public/teachers/khong-ton-tai/leads").contentType(MediaType.APPLICATION_JSON)
                        .content(leadBody("Lead Ma", "0912345678", null, null)))
                .andExpect(status().isNotFound());
    }

    // ----- student portal attendance: teacher name and consistent overview (fix 16) -----

    /** Marks the first past session of the class PRESENT for the enrollment and returns its id. */
    private Long markFirstPastSession(Long teacher, Long classId, Long enrollmentId) {
        SessionResponse past = sessionService.classSessions(teacher, classId).stream()
                .filter(s -> s.endsAt().isBefore(Instant.now())).findFirst().orElseThrow();
        sessionService.markAttendance(teacher, past.id(), new MarkAttendanceRequest(List.of(
                new AttendanceItem(enrollmentId, SessionAttendance.Status.PRESENT, null))));
        return past.id();
    }

    /** Each attendance history row carries the name of the teacher who owns that class. */
    @org.junit.jupiter.api.Test
    void attendanceHistoryRowsCarryTheTeacherName() {
        Long teacher1 = createTeacher("Thầy Một");
        Long teacher2 = createTeacher("Cô Hai");
        LocalDate start = sixWeeksAgoMonday();
        ClassDetailResponse c1 = createClass(teacher1, "Lớp một", FeeModel.PER_SESSION, 100_000, start);
        ClassDetailResponse c2 = createClass(teacher2, "Lớp hai", FeeModel.PER_SESSION, 100_000, start);
        Long[] student = createStudentAccount("Học viên hai thầy");
        enrollAccount(teacher1, student[1], c1.id(), start);
        enrollAccount(teacher2, student[1], c2.id(), start);
        markFirstPastSession(teacher1, c1.id(), teacherStudentService.roster(teacher1, c1.id()).getFirst().enrollmentId());
        markFirstPastSession(teacher2, c2.id(), teacherStudentService.roster(teacher2, c2.id()).getFirst().enrollmentId());
        entityManager.flush();
        StudentAttendanceResponse mine = portalService.attendance(student[0], null);
        assertThat(mine.history()).hasSize(2);
        assertThat(mine.history()).filteredOn(r -> r.classId().equals(c1.id())).singleElement()
                .satisfies(r -> assertThat(r.teacherName()).isEqualTo("Thầy Một"));
        assertThat(mine.history()).filteredOn(r -> r.classId().equals(c2.id())).singleElement()
                .satisfies(r -> assertThat(r.teacherName()).isEqualTo("Cô Hai"));
    }

    /** The overview attendance numbers match the attendance page even when a marked session was cancelled afterwards. */
    @org.junit.jupiter.api.Test
    void overviewAttendanceMatchesAttendancePageAfterASessionIsCancelled() {
        Long teacher = createTeacher("Giáo viên");
        LocalDate start = sixWeeksAgoMonday();
        ClassDetailResponse classroom = createClass(teacher, "Lớp khớp số", FeeModel.PER_SESSION, 100_000, start);
        Long[] student = createStudentAccount("Học viên khớp");
        enrollAccount(teacher, student[1], classroom.id(), start);
        Long enrollmentId = teacherStudentService.roster(teacher, classroom.id()).getFirst().enrollmentId();
        List<SessionResponse> past = sessionService.classSessions(teacher, classroom.id()).stream()
                .filter(s -> s.endsAt().isBefore(Instant.now())).limit(3).toList();
        for (SessionResponse s : past) {
            sessionService.markAttendance(teacher, s.id(), new MarkAttendanceRequest(List.of(
                    new AttendanceItem(enrollmentId, SessionAttendance.Status.PRESENT, null))));
        }
        entityManager.flush();
        jdbc.sql("update classroom.class_sessions set session_status = 'CANCELLED' where id = ?").param(past.getFirst().id()).update();
        entityManager.clear();

        StudentAttendanceResponse attendance = portalService.attendance(student[0], null);
        var overview = portalService.overview(student[0]);
        assertThat(attendance.history()).hasSize(2);
        assertThat(overview.attendedSessions()).isEqualTo(attendance.present() + attendance.late()).isEqualTo(2);
        assertThat(overview.totalMarkedSessions()).isEqualTo(attendance.history().size());
    }

    /** A student sees none of another student's attendance; a student without classes gets empty numbers. */
    @org.junit.jupiter.api.Test
    void attendanceIsIsolatedAndEmptyForStudentWithoutClasses() throws Exception {
        Long teacher = createTeacher("Giáo viên");
        LocalDate start = sixWeeksAgoMonday();
        ClassDetailResponse classroom = createClass(teacher, "Lớp riêng", FeeModel.PER_SESSION, 100_000, start);
        Long[] a = createStudentAccount("Học viên A");
        enrollAccount(teacher, a[1], classroom.id(), start);
        markFirstPastSession(teacher, classroom.id(), teacherStudentService.roster(teacher, classroom.id()).getFirst().enrollmentId());
        entityManager.flush();
        Long[] b = createStudentAccount("Học viên B");
        mockMvc.perform(get("/api/v1/student/attendance").header("Authorization", bearer(b[0], UserRole.STUDENT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.history.length()").value(0))
                .andExpect(jsonPath("$.present").value(0));
        mockMvc.perform(get("/api/v1/student/overview").header("Authorization", bearer(b[0], UserRole.STUDENT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attendedSessions").value(0))
                .andExpect(jsonPath("$.totalMarkedSessions").value(0));
        mockMvc.perform(get("/api/v1/student/attendance").header("Authorization", bearer(a[0], UserRole.STUDENT)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.history.length()").value(1));
    }

    /** A teacher token cannot call the student attendance endpoint. */
    @org.junit.jupiter.api.Test
    void teacherCannotCallStudentAttendance() throws Exception {
        Long teacher = createTeacher("Giáo viên");
        mockMvc.perform(get("/api/v1/student/attendance").header("Authorization", bearer(teacher, UserRole.TEACHER)))
                .andExpect(status().isForbidden());
    }
}