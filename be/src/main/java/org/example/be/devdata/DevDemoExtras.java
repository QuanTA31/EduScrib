package org.example.be.devdata;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.dto.assessment.AssessmentDtos.AttemptSessionResponse;
import org.example.be.dto.assessment.AssessmentDtos.ChoiceRequest;
import org.example.be.dto.assessment.AssessmentDtos.CreateShareLinkRequest;
import org.example.be.dto.assessment.AssessmentDtos.CreatedShareLinkResponse;
import org.example.be.dto.assessment.AssessmentDtos.PartitionRequest;
import org.example.be.dto.assessment.AssessmentDtos.QuestionRequest;
import org.example.be.dto.assessment.AssessmentDtos.QuestionResponse;
import org.example.be.dto.assessment.AssessmentDtos.RandomPickRequest;
import org.example.be.dto.assessment.AssessmentDtos.RuleRequest;
import org.example.be.dto.assessment.AssessmentDtos.SaveAnswerRequest;
import org.example.be.dto.assessment.AssessmentDtos.StartByLinkRequest;
import org.example.be.dto.assessment.AssessmentDtos.TakeQuestion;
import org.example.be.dto.assessment.AssessmentDtos.TestDetailResponse;
import org.example.be.dto.assessment.AssessmentDtos.TestQuestionItem;
import org.example.be.dto.assessment.AssessmentDtos.TestRequest;
import org.example.be.entity.assessment.Test;
import org.example.be.service.assessment.QuestionBankService;
import org.example.be.service.assessment.QuestionPartitionService;
import org.example.be.service.assessment.TestService;
import org.example.be.service.assessment.TestTakingService;
import org.example.be.auth.entity.User;
import org.example.be.auth.entity.UserRole;
import org.example.be.auth.repository.UserRepository;
import org.example.be.auth.service.AuthService;
import org.example.be.dto.material.MaterialDtos.FolderRequest;
import org.example.be.dto.material.MaterialDtos.MaterialResponse;
import org.example.be.dto.material.MaterialDtos.MaterialUpdateRequest;
import org.example.be.dto.material.MaterialDtos.ShareRequest;
import org.example.be.service.material.MaterialService;
import org.example.be.dto.reporting.ReportingDtos.ExportRequest;
import org.example.be.dto.reporting.ReportingDtos.MonthlyReportSummary;
import org.example.be.dto.reporting.ReportingDtos.TemplateResponse;
import org.example.be.entity.reporting.ReportTemplate;
import org.example.be.service.reporting.MonthlyReportService;
import org.example.be.service.reporting.ReportTemplateService;
import org.example.be.dto.subscription.SubscriptionDtos.PaymentRequestResponse;
import org.example.be.dto.subscription.SubscriptionDtos.PlanPriceRequest;
import org.example.be.service.subscription.SubscriptionBillingService;
import org.example.be.service.subscription.SubscriptionService;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Demo data for the modules added after the first seed: tests, materials, Excel templates, monthly reports,
 * plan purchases and an inactive account. Called from {@link DevDataSeeder} (dev profile only).
 */
@Slf4j
@Component
@Profile("dev")
@RequiredArgsConstructor
class DevDemoExtras {

    private final QuestionBankService bankService;
    private final QuestionPartitionService partitionService;
    private final TestService testService;
    private final TestTakingService takingService;
    private final MaterialService materialService;
    private final ReportTemplateService templateService;
    private final MonthlyReportService monthlyReportService;
    private final SubscriptionService subscriptionService;
    private final SubscriptionBillingService billingService;
    private final AuthService authService;
    private final UserRepository userRepository;
    private final JdbcClient jdbc;

    record Classes(Long toan6, Long luyenThi, Long toan3) {
    }

    /**
     * Seeds the extra demo data: plan purchases, tests and attempts, materials, report templates/monthly reports and an
     * inactive account.
     */
    void seed(Long ha, Long duc, Classes classes, Long minhAnhUserId, LocalDate today) {
        seedPlans(ha, duc);
        seedTests(ha, classes, minhAnhUserId);
        seedMaterials(ha, classes);
        seedReports(ha, classes, today);
        seedInactiveAccount();
    }

    // ----- plans (demo prices only in dev: real prices are set by the admin later) -----

    /**
     * Demo plan prices, storage add-on catalog, a PRO subscription close to renewal with a confirmed storage add-on
     * (ends with the plan) and a pending plan payment.
     */
    private void seedPlans(Long ha, Long duc) {
        Long adminId = jdbc.sql("select id from identity.users where role = 'ADMIN'").query(Long.class).single();
        Map<String, long[]> prices = Map.of("BASIC", new long[]{99_000, 990_000}, "PRO", new long[]{199_000, 1_990_000},
                "STUDIO", new long[]{399_000, 3_990_000});
        prices.forEach((plan, amounts) -> {
            subscriptionService.addPrice(adminId, plan, new PlanPriceRequest("MONTHLY", amounts[0], null));
            subscriptionService.addPrice(adminId, plan, new PlanPriceRequest("YEARLY", amounts[1], null));
        });
        // Cô Hà: PRO monthly ending in 5 days → renewal reminder demo
        jdbc.sql("""
                        update subscription.teacher_subscriptions
                        set billing_cycle = 'MONTHLY', locked_price_amount = 199000,
                            current_period_start = now() - interval '25 days', current_period_end = now() + interval '5 days'
                        where teacher_id = ? and subscription_status = 'ACTIVE'
                        """).param(ha).update();
        // The four default storage add-on tiers (+5/+10/+25/+50 GB) come from the baseline seed migration, so no catalog seeding here
        // Cô Hà bought +5 GB until the end of her PRO period (prorated), confirmed by the admin
        PaymentRequestResponse addon = billingService.requestStorageAddon(ha, "PLUS_5GB", null);
        billingService.confirm(adminId, addon.id(), "FT-DEMO-ADDON");
        // Thầy Đức asked to upgrade to BASIC and is waiting for the admin to confirm the transfer
        billingService.requestPlan(duc, "BASIC", "MONTHLY");
    }

    // ----- tests (Module 3) -----

    /**
     * Demo question bank (nested partitions, a few questions still missing their answer key), a published link test
     * with graded attempts and a draft random test.
     */
    private void seedTests(Long ha, Classes classes, Long minhAnhUserId) {
        Long subject = bankService.subjects(ha).stream().findFirst().map(QuestionBankService.SubjectOption::id).orElse(null);
        Long math6 = partitionService.save(ha, null, new PartitionRequest("Toán 6", subject, null, null)).id();
        Long integers = partitionService.save(ha, null, new PartitionRequest("Chương 1 – Số nguyên", null, math6, null)).id();
        Long fractions = partitionService.save(ha, null, new PartitionRequest("Chương 2 – Phân số", null, math6, null)).id();
        Long geometry = partitionService.save(ha, null, new PartitionRequest("Hình học cơ bản", subject, null, null)).id();

        List<QuestionResponse> fractionQuestions = new ArrayList<>();
        fractionQuestions.add(choice(ha, fractions, "Phân số nào bằng 1/2?", 1, "Nhân cả tử và mẫu với cùng một số.", "2/4", "2/3", "3/5", "1/3"));
        fractionQuestions.add(choice(ha, fractions, "Kết quả của 1/3 + 1/6 là", 2, "Quy đồng mẫu 6: 2/6 + 1/6 = 3/6 = 1/2.", "1/2", "2/9", "1/9", "2/6"));
        fractionQuestions.add(choice(ha, fractions, "Phân số tối giản của 12/18 là", 2, null, "2/3", "4/6", "6/9", "3/4"));
        fractionQuestions.add(choice(ha, fractions, "Phân số nào lớn hơn 1/2?", 2, "So sánh với 4/8: 5/8 > 4/8.", "5/8", "2/5", "3/8", "1/3"));
        fractionQuestions.add(bankService.create(ha, new QuestionRequest(fractions, "Phân số 5/5 bằng 1.", 1, null,
                List.of(new ChoiceRequest("Đúng", true), new ChoiceRequest("Sai", false)), null, null)));
        fractionQuestions.add(choice(ha, fractions, "3/4 = ?/8", 1, "Nhân tử và mẫu với 2.", "6", "4", "3", "8"));
        // pasted earlier without an answer key: the teacher still has to set it
        bankService.create(ha, new QuestionRequest(fractions, "Một lớp có 30 học sinh, 2/5 số học sinh thích bóng đá. Số học sinh thích bóng đá là",
                3, null, List.of(new ChoiceRequest("12", false), new ChoiceRequest("10", false), new ChoiceRequest("15", false),
                new ChoiceRequest("6", false)), "Lớp 6", "Sách bài tập"));
        choice(ha, integers, "(-5) + 8 = ?", 1, null, "3", "-3", "13", "-13");
        choice(ha, integers, "Số nguyên nhỏ nhất trong các số -7, 2, -1, 0 là", 1, null, "-7", "-1", "0", "2");
        choice(ha, integers, "Tích (-3) × (-4) bằng", 2, "Âm nhân âm ra dương.", "12", "-12", "7", "-7");
        choice(ha, integers, "Giá trị tuyệt đối của -9 là", 1, null, "9", "-9", "0", "81");
        choice(ha, integers, "(-12) : 3 = ?", 2, null, "-4", "4", "-36", "36");
        choice(ha, geometry, "Tổng số đo ba góc của một tam giác là", 1, null, "180°", "90°", "360°", "270°");
        choice(ha, geometry, "Hình vuông cạnh 5 cm có chu vi bằng", 1, "Chu vi = 4 × cạnh.", "20 cm", "25 cm", "10 cm", "15 cm");
        bankService.create(ha, new QuestionRequest(geometry, "Hình chữ nhật có chiều dài 6 cm, chiều rộng 4 cm. Diện tích là",
                1, null, List.of(new ChoiceRequest("24 cm²", false), new ChoiceRequest("20 cm²", false),
                new ChoiceRequest("10 cm²", false)), null, null));

        // Test 1: Toán 6A, built from the "Phân số" partition (10 points shared equally), published, shared by link
        TestDetailResponse quiz = testService.saveTest(ha, null, new TestRequest("Kiểm tra 15 phút – Phân số",
                "Chọn một đáp án đúng cho mỗi câu.", classes.toan6(), 15, null, Instant.now().plus(14, ChronoUnit.DAYS), false, 2,
                Test.ResultVisibility.SCORE_AND_ANSWERS, null, false, false, null,
                fractionQuestions.stream().map(q -> new TestQuestionItem(q.id(), null)).toList(), null, true));
        CreatedShareLinkResponse link = testService.createShareLink(ha, quiz.summary().id(), new CreateShareLinkRequest("123456"));
        log.info("Demo test link (passcode 123456): {}", link.url());

        // Minh Anh (account) takes it with right answers; somebody types a name on the link page and gets most wrong
        AttemptSessionResponse mine = takingService.startForStudent(minhAnhUserId, quiz.summary().id());
        answerAll(mine, true);
        takingService.submit(mine.attemptToken());
        String rawLink = link.url().substring(link.url().lastIndexOf('/') + 1);
        AttemptSessionResponse anonymous = takingService.startByLink(rawLink, new StartByLinkRequest("123456", "Hoàng Nam"));
        answerAll(anonymous, false);
        takingService.submit(anonymous.attemptToken());

        // Test 2: random test from the "Số nguyên" partition for Luyện thi (login only), still a draft
        List<RuleRequest> rules = List.of(new RuleRequest(integers, true, 1, 2), new RuleRequest(integers, true, null, 2));
        List<QuestionResponse> picked = bankService.randomPick(ha, new RandomPickRequest(rules, null)).questions();
        testService.saveTest(ha, null, new TestRequest("Luyện tập số nguyên (đề ngẫu nhiên)", null, classes.luyenThi(), 20,
                null, null, true, 3, Test.ResultVisibility.SCORE_ONLY, null, false, false, null,
                picked.stream().map(q -> new TestQuestionItem(q.id(), null)).toList(), rules, false));
    }

    /** Creates a single-choice question with the correct answer at a position that varies by content. */
    private QuestionResponse choice(Long teacher, Long partition, String content, int difficulty, String explanation,
                                    String correct, String... wrong) {
        List<ChoiceRequest> choices = new ArrayList<>();
        for (String w : wrong) {
            choices.add(new ChoiceRequest(w, false));
        }
        // Put the right answer at a varying position (A–D) so the demo is not "always A"
        choices.add(Math.floorMod(content.hashCode(), wrong.length + 1), new ChoiceRequest(correct, true));
        return bankService.create(teacher, new QuestionRequest(partition, content, difficulty, explanation, choices, "Lớp 6", null));
    }

    /** good = right answers everywhere; otherwise only the first question right and the others wrong. */
    private void answerAll(AttemptSessionResponse session, boolean good) {
        boolean first = true;
        for (TakeQuestion q : session.questions()) {
            takingService.saveAnswer(session.attemptToken(), new SaveAnswerRequest(q.testQuestionId(), choiceOf(q.testQuestionId(), good || first)));
            first = false;
        }
    }

    /** The correct choice, or the first wrong one. */
    private Long choiceOf(Long testQuestionId, boolean correct) {
        return jdbc.sql("""
                        select c.id from learning.question_choices c
                        join learning.test_questions tq on tq.question_id = c.question_id
                        where tq.id = ? and c.is_correct = ? order by c.display_order limit 1
                        """).params(testQuestionId, correct).query(Long.class).single();
    }

    // ----- materials (Module 2) -----

    /** Demo folders, tags and shared materials. */
    private void seedMaterials(Long ha, Classes classes) {
        Long toan6Folder = materialService.saveFolder(ha, null, new FolderRequest("Toán 6", null)).id();
        Long examFolder = materialService.saveFolder(ha, null, new FolderRequest("Luyện thi vào 10", null)).id();
        materialService.saveFolder(ha, null, new FolderRequest("Đề tham khảo", examFolder));
        Long tagTheory = materialService.createTag(ha, "Lý thuyết").id();
        Long tagExercise = materialService.createTag(ha, "Bài tập").id();
        Long tagAnswers = materialService.createTag(ha, "Đáp án").id();

        MaterialResponse summary = materialService.upload(ha, toan6Folder, "Tóm tắt lý thuyết phân số", null, "tom-tat-phan-so.txt",
                "text/plain", text("TÓM TẮT LÝ THUYẾT PHÂN SỐ\n1. Phân số a/b với b khác 0.\n2. Hai phân số bằng nhau khi a×d = b×c.\n3. Rút gọn: chia cả tử và mẫu cho ƯCLN."));
        materialService.update(ha, summary.id(), new MaterialUpdateRequest("Tóm tắt lý thuyết phân số", "Dùng cho chương 2 lớp 6.",
                toan6Folder, null, Set.of(tagTheory), "Phân số, rút gọn phân số, phân số bằng nhau, ƯCLN"));
        materialService.share(ha, summary.id(), new ShareRequest(Set.of(classes.toan6()), Set.of()));

        MaterialResponse homework = materialService.upload(ha, toan6Folder, "Phiếu bài tập tuần 3", null, "bai-tap-tuan-3.txt",
                "text/plain", text("PHIẾU BÀI TẬP TUẦN 3\nBài 1. Rút gọn 18/24.\nBài 2. So sánh 3/4 và 5/7.\nBài 3. Tính 2/3 + 1/4."));
        materialService.update(ha, homework.id(), new MaterialUpdateRequest("Phiếu bài tập tuần 3", null, toan6Folder, null,
                Set.of(tagExercise), "Rút gọn so sánh phân số cộng phân số"));
        materialService.share(ha, homework.id(), new ShareRequest(Set.of(classes.toan6()), Set.of()));

        MaterialResponse exam = materialService.upload(ha, examFolder, "Đề thi thử vào 10 – lần 1 (có đáp án)", null, "de-thi-thu-lan-1.txt",
                "text/plain", text("ĐỀ THI THỬ VÀO LỚP 10 – MÔN TOÁN\nCâu 1 (2 điểm). Giải phương trình x² − 5x + 6 = 0.\nĐÁP ÁN: x = 2; x = 3."));
        materialService.update(ha, exam.id(), new MaterialUpdateRequest("Đề thi thử vào 10 – lần 1 (có đáp án)", null, examFolder, null,
                Set.of(tagAnswers, tagExercise), "Đề thi thử vào 10 phương trình bậc hai đáp án"));
        materialService.share(ha, exam.id(), new ShareRequest(Set.of(classes.luyenThi()), Set.of()));
    }

    /** UTF-8 bytes of a text, used as demo file content. */
    private static byte[] text(String content) {
        return content.getBytes(StandardCharsets.UTF_8);
    }

    // ----- reports (Module R + monthly reports) -----

    /** Demo report templates, one export and last month's monthly reports. */
    private void seedReports(Long ha, Classes classes, LocalDate today) {
        TemplateResponse roster = templateService.upload(ha, "Danh sách lớp (mẫu trung tâm)", "Mẫu gợi ý của hệ thống",
                ReportTemplate.DataSource.CLASS_ROSTER, "danh-sach-lop.xlsx", templateService.sample(ReportTemplate.DataSource.CLASS_ROSTER).content());
        templateService.upload(ha, "Sổ điểm danh tháng", null, ReportTemplate.DataSource.ATTENDANCE, "diem-danh-thang.xlsx",
                templateService.sample(ReportTemplate.DataSource.ATTENDANCE).content());
        templateService.upload(ha, "Bảng học phí", null, ReportTemplate.DataSource.TUITION, "hoc-phi.xlsx",
                templateService.sample(ReportTemplate.DataSource.TUITION).content());
        templateService.upload(ha, "Mẫu cũ (còn lỗi)", "Dùng nhầm ô của mẫu học phí cho bảng điểm", ReportTemplate.DataSource.GRADES,
                "mau-loi.xlsx", templateService.sample(ReportTemplate.DataSource.TUITION).content());
        templateService.export(ha, roster.id(), new ExportRequest(classes.toan6(), null, null, null));

        LocalDate lastMonth = YearMonth.from(today).minusMonths(1).atDay(1);
        List<MonthlyReportSummary> reports = monthlyReportService.generate(ha, classes.toan6(), lastMonth);
        for (MonthlyReportSummary report : reports) {
            monthlyReportService.updateComment(ha, report.id(), switch (report.studentName()) {
                case "Minh Anh" -> "Con học chăm, làm bài tập đầy đủ. Cần cẩn thận hơn khi quy đồng mẫu số.";
                case "Bảo Lâm" -> "Tiến bộ rõ ở phần phân số. Tháng tới cố gắng đi học đúng giờ.";
                default -> "Con hoàn thành tốt nội dung tháng. Duy trì luyện tập ở nhà 20 phút mỗi ngày.";
            });
        }
        monthlyReportService.publish(ha, reports.stream()
                .filter(r -> r.studentName().equals("Minh Anh") || r.studentName().equals("Bảo Lâm"))
                .map(MonthlyReportSummary::id).toList());
    }

    // ----- inactive account (Module Z) -----

    /** A student account inactive for over a year, for the cleanup screen. */
    private void seedInactiveAccount() {
        User stale = authService.createUser(UserRole.STUDENT, null, "hocviencu", DevDataSeeder.STUDENT_PASSWORD);
        stale.setLastLoginAt(Instant.now().minus(400, ChronoUnit.DAYS));
        stale.setLastActivityAt(Instant.now().minus(400, ChronoUnit.DAYS));
        userRepository.save(stale);
        jdbc.sql("insert into identity.students (user_id, display_name) values (?, 'Học viên cũ')").param(stale.getId()).update();
    }
}
