package org.example.be.service.assessment;

import lombok.RequiredArgsConstructor;
import org.example.be.dto.assessment.AssessmentDtos.AttemptAnswerResponse;
import org.example.be.dto.assessment.AssessmentDtos.AttemptDetailResponse;
import org.example.be.dto.assessment.AssessmentDtos.AttemptSummaryResponse;
import org.example.be.dto.assessment.AssessmentDtos.ChoiceStat;
import org.example.be.dto.assessment.AssessmentDtos.CreateShareLinkRequest;
import org.example.be.dto.assessment.AssessmentDtos.CreatedShareLinkResponse;
import org.example.be.dto.assessment.AssessmentDtos.AutoMatchResponse;
import org.example.be.dto.assessment.AssessmentDtos.ExportToGradebookRequest;
import org.example.be.dto.assessment.AssessmentDtos.ExportedTestRef;
import org.example.be.dto.assessment.AssessmentDtos.GradebookExportResponse;
import org.example.be.dto.assessment.AssessmentDtos.ExportToGradebookResponse;
import org.example.be.dto.assessment.AssessmentDtos.QuestionResponse;
import org.example.be.dto.assessment.AssessmentDtos.QuestionStat;
import org.example.be.dto.assessment.AssessmentDtos.RegradeResponse;
import org.example.be.dto.assessment.AssessmentDtos.RuleRequest;
import org.example.be.dto.assessment.AssessmentDtos.RuleResponse;
import org.example.be.dto.assessment.AssessmentDtos.SaveTestQuestionsRequest;
import org.example.be.dto.assessment.AssessmentDtos.ShareLinkResponse;
import org.example.be.dto.assessment.AssessmentDtos.TestDetailResponse;
import org.example.be.dto.assessment.AssessmentDtos.TestQuestionItem;
import org.example.be.dto.assessment.AssessmentDtos.TestQuestionResponse;
import org.example.be.dto.assessment.AssessmentDtos.TestRequest;
import org.example.be.dto.assessment.AssessmentDtos.TestStatsResponse;
import org.example.be.dto.assessment.AssessmentDtos.TestSummaryResponse;
import org.example.be.dto.assessment.AssessmentDtos.TestsOverviewResponse;
import org.example.be.entity.assessment.Question;
import org.example.be.entity.assessment.QuestionChoice;
import org.example.be.entity.assessment.Test;
import org.example.be.entity.assessment.TestAttempt;
import org.example.be.entity.assessment.TestAttemptAnswer;
import org.example.be.entity.assessment.TestGenerationRule;
import org.example.be.entity.assessment.TestQuestion;
import org.example.be.entity.assessment.TestShareLink;
import org.example.be.repository.assessment.QuestionChoiceRepository;
import org.example.be.repository.assessment.QuestionRepository;
import org.example.be.repository.assessment.TestAttemptAnswerRepository;
import org.example.be.repository.assessment.TestAttemptRepository;
import org.example.be.repository.assessment.TestGenerationRuleRepository;
import org.example.be.repository.assessment.TestQuestionRepository;
import org.example.be.repository.assessment.TestRepository;
import org.example.be.repository.assessment.TestShareLinkRepository;
import org.example.be.entity.classroom.ClassEnrollment;
import org.example.be.entity.classroom.Classroom;
import org.example.be.repository.classroom.ClassEnrollmentRepository;
import org.example.be.repository.classroom.ClassroomRepository;
import org.example.be.service.classroom.ClassroomAccess;
import org.example.be.service.audit.AuditLogService;
import org.example.be.config.EduscribProperties;
import org.example.be.util.ExcelKit;
import org.example.be.exception.ApiException;
import org.example.be.util.SecureTokens;
import org.example.be.dto.grading.GradingDtos.ItemRequest;
import org.example.be.dto.grading.GradingDtos.ItemResponse;
import org.example.be.dto.grading.GradingDtos.SaveScoresRequest;
import org.example.be.dto.grading.GradingDtos.ScoreItem;
import org.example.be.entity.grading.GradeComponent;
import org.example.be.entity.grading.GradeItem;
import org.example.be.repository.grading.GradeComponentRepository;
import org.example.be.repository.grading.GradeItemRepository;
import org.example.be.repository.grading.GradeItemScoreRepository;
import org.example.be.service.grading.GradebookService;
import org.example.be.service.notification.NotificationService;
import org.example.be.entity.user.Student;
import org.example.be.repository.user.StudentRepository;
import org.example.be.repository.user.TeacherStudentRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Teacher side of tests: building from the bank, publishing, sharing, results, regrading and gradebook export. */
@Service
@RequiredArgsConstructor
public class TestService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final TestRepository testRepository;
    private final TestQuestionRepository testQuestionRepository;
    private final TestGenerationRuleRepository ruleRepository;
    private final TestShareLinkRepository shareLinkRepository;
    private final TestAttemptRepository attemptRepository;
    private final TestAttemptAnswerRepository answerRepository;
    private final QuestionRepository questionRepository;
    private final QuestionChoiceRepository choiceRepository;
    private final QuestionMapper mapper;
    private final QuestionBankService questionBankService;
    private final QuestionPartitionService partitionService;
    private final ClassroomAccess classroomAccess;
    private final ClassroomRepository classroomRepository;
    private final ClassEnrollmentRepository enrollmentRepository;
    private final StudentRepository studentRepository;
    private final TeacherStudentRepository teacherStudentRepository;
    private final GradeComponentRepository componentRepository;
    private final GradeItemRepository gradeItemRepository;
    private final GradeItemScoreRepository gradeItemScoreRepository;
    private final GradebookService gradebookService;
    private final NotificationService notificationService;
    private final AuditLogService auditLogService;
    private final PasswordEncoder passwordEncoder;
    private final EduscribProperties properties;
    private final JdbcClient jdbc;
    private final AttemptAutoMatcher attemptAutoMatcher;
    private final TestTakingService testTakingService;

    // ----- tests -----

    /** Teacher's active tests, newest first. */
    @Transactional(readOnly = true)
    public List<TestSummaryResponse> tests(Long teacherId) {
        return summaries(testRepository.findByTeacherIdAndDeletedAtIsNullOrderByCreatedAtDesc(teacherId));
    }

    /**
     * Full test detail for the teacher: summary, questions with points, generation rules with available counts, and
     * active share links.
     */
    @Transactional(readOnly = true)
    public TestDetailResponse test(Long teacherId, Long testId) {
        Test test = requireTest(teacherId, testId);
        List<TestQuestion> testQuestions = testQuestionRepository.findByTestIdOrderByDisplayOrderAscIdAsc(testId);
        Map<Long, QuestionResponse> questions = mapper.byId(questionRepository.findByIdIn(
                testQuestions.stream().map(TestQuestion::getQuestionId).toList()));
        List<TestQuestionResponse> items = testQuestions.stream()
                .map(tq -> new TestQuestionResponse(tq.getId(), tq.getDisplayOrder(), tq.getPoints(), questions.get(tq.getQuestionId())))
                .toList();
        PartitionTree tree = partitionService.tree(teacherId);
        List<RuleResponse> rules = ruleRepository.findByTestId(testId).stream()
                .map(r -> {
                    RuleRequest rule = toRequest(r);
                    long available = tree.contains(r.getPartitionId()) ? questionBankService.pool(teacherId, tree, rule).size() : 0;
                    return questionBankService.ruleResponse(r.getId(), rule, tree, available);
                })
                .toList();
        List<ShareLinkResponse> links = shareLinkRepository.findByTestIdAndRevokedAtIsNull(testId).stream()
                .map(l -> new ShareLinkResponse(l.getId(), l.getCreatedAt())).toList();
        return new TestDetailResponse(summaries(List.of(test)).getFirst(), test.getTestDescription(),
                test.getMaxAttemptsPerTaker(), test.getResultVisibility(), items, rules, links, test.isShuffleQuestions(),
                test.isShuffleChoices(), test.getScorePolicy(), attemptRepository.findByTestIdOrderByStartedAtDesc(testId).isEmpty());
    }

    /**
     * Creates or updates test settings; the class must be the teacher's, the window must be valid and login-only tests
     * need a class. The wizard also sends the question list and random rules (replaced when not null) and may publish
     * right away.
     */
    @Transactional
    public TestDetailResponse saveTest(Long teacherId, Long testId, TestRequest request) {
        Test test = testId == null ? new Test() : requireTest(teacherId, testId);
        List<Long> classIds = request.classIds() != null && !request.classIds().isEmpty()
                ? request.classIds().stream().filter(Objects::nonNull).distinct().toList()
                : request.classId() != null ? List.of(request.classId()) : List.of();
        classIds.forEach(id -> classroomAccess.requireClass(teacherId, id));
        if (request.opensAt() != null && request.closesAt() != null && !request.closesAt().isAfter(request.opensAt())) {
            throw ApiException.badRequest("Thời điểm đóng phải sau thời điểm mở");
        }
        if (request.requiresLogin() && classIds.isEmpty()) {
            throw ApiException.badRequest("Bài chỉ dành cho học viên đăng nhập cần chọn lớp");
        }
        test.setTeacherId(teacherId);
        test.setTestTitle(request.title().trim());
        test.setTestDescription(blankToNull(request.description()));
        // the main class (used by the gradebook export) is the requested classId when it is in the list
        test.setClassId(classIds.isEmpty() ? null
                : request.classId() != null && classIds.contains(request.classId()) ? request.classId() : classIds.getFirst());
        test.getClassIds().clear();
        test.getClassIds().addAll(classIds);
        test.setShuffleQuestions(Boolean.TRUE.equals(request.shuffleQuestions()));
        test.setShuffleChoices(Boolean.TRUE.equals(request.shuffleChoices()));
        test.setScorePolicy(request.scorePolicy() != null ? request.scorePolicy() : Test.ScorePolicy.HIGHEST);
        test.setDurationMinutes(request.durationMinutes());
        test.setOpensAt(request.opensAt());
        test.setClosesAt(request.closesAt());
        test.setRequiresLogin(request.requiresLogin());
        test.setMaxAttemptsPerTaker(request.maxAttemptsPerTaker());
        test.setResultVisibility(request.resultVisibility());
        testRepository.saveAndFlush(test);
        if (request.questions() != null || request.rules() != null) {
            if (testId != null) {
                requireEditable(teacherId, testId);
            }
            if (request.questions() != null) {
                writeQuestions(teacherId, test.getId(), request.questions());
            }
            if (request.rules() != null) {
                writeRules(teacherId, test.getId(), request.rules());
            }
        }
        if (Boolean.TRUE.equals(request.publish()) && test.getTestStatus() == Test.Status.DRAFT) {
            return setStatus(teacherId, test.getId(), Test.Status.PUBLISHED);
        }
        return test(teacherId, test.getId());
    }

    /** Soft-deletes a test: submits its in-progress attempts, then revokes its share links. */
    @Transactional
    public void deleteTest(Long teacherId, Long testId) {
        Test test = requireTest(teacherId, testId);
        testTakingService.finalizeAllInProgress(test);
        test.setDeletedAt(Instant.now());
        shareLinkRepository.findByTestIdAndRevokedAtIsNull(testId).forEach(l -> l.setRevokedAt(Instant.now()));
    }

    /**
     * Changes test status: publishing needs questions that all have an answer key, returning to draft is blocked once
     * attempted; class students are notified on first publish.
     */
    @Transactional
    public TestDetailResponse setStatus(Long teacherId, Long testId, Test.Status status) {
        Test test = requireTest(teacherId, testId);
        if (status == Test.Status.PUBLISHED) {
            List<TestQuestion> questions = testQuestionRepository.findByTestIdOrderByDisplayOrderAscIdAsc(testId);
            if (questions.isEmpty()) {
                throw ApiException.badRequest("Thêm ít nhất một câu hỏi trước khi phát hành bài");
            }
            Set<Long> answered = choiceRepository.findAnsweredQuestionIds(questions.stream().map(TestQuestion::getQuestionId).toList());
            List<String> missing = new ArrayList<>();
            for (int i = 0; i < questions.size(); i++) {
                if (!answered.contains(questions.get(i).getQuestionId())) {
                    missing.add(String.valueOf(i + 1));
                }
            }
            if (!missing.isEmpty()) {
                throw ApiException.badRequest("Câu " + String.join(", ", missing)
                        + " chưa có đáp án đúng. Hãy đặt đáp án trước khi phát hành.");
            }
        }
        if (status == Test.Status.DRAFT && !attemptRepository.findByTestIdOrderByStartedAtDesc(testId).isEmpty()) {
            throw ApiException.badRequest("Bài đã có người làm, không thể chuyển về nháp");
        }
        boolean firstPublish = test.getTestStatus() == Test.Status.DRAFT && status == Test.Status.PUBLISHED;
        test.setTestStatus(status);
        if (status == Test.Status.CLOSED) {
            testTakingService.finalizeAllInProgress(test);
        }
        if (firstPublish && !TestTakingService.assignedClasses(test).isEmpty()) {
            notifyClass(test);
        }
        return test(teacherId, testId);
    }

    /** Notifies current students (with accounts) of the test's class about a newly published test. */
    private void notifyClass(Test test) {
        List<Long> studentIds = TestTakingService.assignedClasses(test).stream()
                .flatMap(classId -> enrollmentRepository.findCurrentByClassId(classId).stream())
                .map(ClassEnrollment::getStudentId).distinct().toList();
        studentRepository.findAllById(studentIds).stream()
                .map(Student::getUserId).filter(Objects::nonNull).distinct()
                .forEach(userId -> notificationService.notify(userId, "TEST_PUBLISHED", "Bài kiểm tra mới: " + test.getTestTitle(),
                        test.getDurationMinutes() != null ? "Thời gian làm bài " + test.getDurationMinutes() + " phút." : null,
                        "/learn/tests"));
    }

    // ----- questions of a test -----

    /**
     * Replaces the question list of an editable test (order = list order) and optionally its saved random rules. When
     * any item has no points, 10 points are shared equally ({@link GradingEngine#distribute}). Every question must be
     * the teacher's and appear once.
     */
    @Transactional
    public TestDetailResponse replaceQuestions(Long teacherId, Long testId, SaveTestQuestionsRequest request) {
        requireEditable(teacherId, testId);
        writeQuestions(teacherId, testId, request.items());
        if (request.rules() != null) {
            writeRules(teacherId, testId, request.rules());
        }
        return test(teacherId, testId);
    }

    /** Writes the question list of a test (caller checked it is editable). */
    private void writeQuestions(Long teacherId, Long testId, List<TestQuestionItem> items) {
        Set<Long> seen = new HashSet<>();
        for (TestQuestionItem item : items) {
            questionBankService.requireQuestion(teacherId, item.questionId());
            if (!seen.add(item.questionId())) {
                throw ApiException.badRequest("Một câu hỏi chỉ được xuất hiện 1 lần trong bài");
            }
        }
        boolean equal = items.stream().anyMatch(i -> i.points() == null);
        List<BigDecimal> shares = GradingEngine.distribute(items.size(), GradingEngine.DEFAULT_TOTAL);
        testQuestionRepository.deleteByTestId(testId);
        for (int i = 0; i < items.size(); i++) {
            TestQuestion tq = new TestQuestion();
            tq.setTestId(testId);
            tq.setQuestionId(items.get(i).questionId());
            tq.setPoints(equal ? shares.get(i) : items.get(i).points());
            tq.setDisplayOrder(i);
            testQuestionRepository.save(tq);
        }
        testQuestionRepository.flush();
    }

    /** Replaces the saved random rules of a test; every partition must be the teacher's. */
    private void writeRules(Long teacherId, Long testId, List<RuleRequest> rules) {
        PartitionTree tree = partitionService.tree(teacherId);
        ruleRepository.deleteByTestId(testId);
        for (RuleRequest r : rules) {
            if (!tree.contains(r.partitionId())) {
                throw ApiException.notFound("phân vùng");
            }
            TestGenerationRule rule = new TestGenerationRule();
            rule.setTestId(testId);
            rule.setPartitionId(r.partitionId());
            rule.setDifficultyLevel(r.difficultyLevel() == null ? null : r.difficultyLevel().shortValue());
            rule.setIncludeChildren(!Boolean.FALSE.equals(r.includeChildren()));
            rule.setQuestionCount(r.questionCount());
            ruleRepository.save(rule);
        }
    }

    /** Saved rule as a request record (to reuse the picker). */
    private static RuleRequest toRequest(TestGenerationRule r) {
        return new RuleRequest(r.getPartitionId(), r.isIncludeChildren(),
                r.getDifficultyLevel() == null ? null : r.getDifficultyLevel().intValue(), r.getQuestionCount());
    }

    // ----- share links -----

    /**
     * Creates a public link with a passcode (random 6 digits when not given); refused for login-only tests. The raw URL
     * and passcode are returned only once.
     */
    @Transactional
    public CreatedShareLinkResponse createShareLink(Long teacherId, Long testId, CreateShareLinkRequest request) {
        Test test = requireTest(teacherId, testId);
        if (test.isRequiresLogin()) {
            throw ApiException.badRequest("Bài chỉ dành cho học viên đăng nhập, không tạo link làm bài tự do");
        }
        String passcode = request.passcode() == null || request.passcode().isBlank()
                ? String.format("%06d", RANDOM.nextInt(1_000_000)) : request.passcode().trim();
        String raw = SecureTokens.randomUrlToken();
        TestShareLink link = new TestShareLink();
        link.setTestId(testId);
        link.setTokenHash(SecureTokens.sha256Hex(raw));
        link.setPasscodeHash(passwordEncoder.encode(passcode));
        shareLinkRepository.save(link);
        return new CreatedShareLinkResponse(link.getId(), properties.appUrl().replaceAll("/+$", "") + "/test/" + raw, passcode);
    }

    /** Revokes a share link of the teacher's test. */
    @Transactional
    public void revokeShareLink(Long teacherId, Long linkId) {
        TestShareLink link = shareLinkRepository.findById(linkId).orElseThrow(() -> ApiException.notFound("link"));
        requireTest(teacherId, link.getTestId());
        link.setRevokedAt(Instant.now());
    }

    // ----- attempts & grading -----

    /** All attempts of one of the teacher's tests, newest first. */
    @Transactional(readOnly = true)
    public List<AttemptSummaryResponse> attempts(Long teacherId, Long testId) {
        requireTest(teacherId, testId);
        return attemptSummaries(testId, attemptRepository.findByTestIdOrderByStartedAtDesc(testId));
    }

    /** One attempt with each answer, its question (with the correct choice) and awarded points, for teacher review. */
    @Transactional(readOnly = true)
    public AttemptDetailResponse attempt(Long teacherId, Long attemptId) {
        TestAttempt attempt = requireAttempt(teacherId, attemptId);
        Test test = testRepository.findById(attempt.getTestId()).orElseThrow();
        List<TestQuestion> testQuestions = testQuestionRepository.findByTestIdOrderByDisplayOrderAscIdAsc(test.getId());
        Map<Long, QuestionResponse> questions = mapper.byId(questionRepository.findByIdIn(
                testQuestions.stream().map(TestQuestion::getQuestionId).toList()));
        Map<Long, TestAttemptAnswer> answers = answerRepository.findByAttemptId(attemptId).stream()
                .collect(Collectors.toMap(TestAttemptAnswer::getTestQuestionId, Function.identity()));
        List<AttemptAnswerResponse> items = new ArrayList<>();
        int number = 1;
        for (TestQuestion tq : testQuestions) {
            TestAttemptAnswer a = answers.get(tq.getId());
            items.add(new AttemptAnswerResponse(tq.getId(), number++, questions.get(tq.getQuestionId()), tq.getPoints(),
                    a == null ? null : selected(a), a == null ? null : a.getCorrect(), a == null ? null : a.getAwardedPoints()));
        }
        return new AttemptDetailResponse(attemptSummaries(test.getId(), List.of(attempt)).getFirst(), test.getId(),
                test.getTestTitle(), test.getClassId(), items);
    }

    /**
     * Re-grades every submitted answer to a bank question after its answer key was corrected, in all of the teacher's
     * tests, and re-totals the affected attempts. Scores already copied to the gradebook are not changed; the tests
     * with changed attempts that sit in a gradebook column are returned as {@code exportedTests} so the teacher can
     * export again.
     */
    @Transactional
    public RegradeResponse regradeQuestion(Long teacherId, Long questionId) {
        questionBankService.requireQuestion(teacherId, questionId);
        Map<Long, TestQuestion> testQuestions = testQuestionRepository.findByQuestionId(questionId).stream()
                .filter(tq -> testRepository.findByIdAndTeacherIdAndDeletedAtIsNull(tq.getTestId(), teacherId).isPresent())
                .collect(Collectors.toMap(TestQuestion::getId, Function.identity()));
        if (testQuestions.isEmpty()) {
            return new RegradeResponse(0, 0, 0, List.of());
        }
        List<QuestionChoice> choices = mapper.choices(List.of(questionId)).getOrDefault(questionId, List.of());
        Map<Long, TestAttempt> attempts = new HashMap<>();
        Set<Long> changed = new HashSet<>();
        for (TestAttemptAnswer answer : answerRepository.findByTestQuestionIdIn(testQuestions.keySet())) {
            TestAttempt attempt = attempts.computeIfAbsent(answer.getAttemptId(), id -> attemptRepository.findById(id).orElseThrow());
            if (attempt.getAttemptStatus() == TestAttempt.Status.IN_PROGRESS) {
                continue;
            }
            BigDecimal before = answer.getAwardedPoints();
            GradingEngine.grade(testQuestions.get(answer.getTestQuestionId()), answer, choices);
            if (before == null || before.compareTo(answer.getAwardedPoints()) != 0) {
                changed.add(attempt.getId());
            }
        }
        answerRepository.flush();
        int graded = 0;
        for (TestAttempt attempt : attempts.values()) {
            if (attempt.getAttemptStatus() == TestAttempt.Status.IN_PROGRESS) {
                continue;
            }
            BigDecimal total = answerRepository.findByAttemptId(attempt.getId()).stream().map(TestAttemptAnswer::getAwardedPoints)
                    .filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
            attempt.setTotalScore(total);
            attempt.setAttemptStatus(TestAttempt.Status.GRADED);
            graded++;
        }
        auditLogService.record(teacherId, teacherId, "QUESTION_REGRADED", "questions", questionId, null,
                Map.of("attempts", graded, "changed", changed.size()));
        List<Long> affectedTestIds = attempts.values().stream().filter(a -> changed.contains(a.getId()))
                .map(TestAttempt::getTestId).distinct().toList();
        Set<Long> exportedIds = affectedTestIds.isEmpty() ? Set.of() : gradeItemRepository.findExportedTestIds(affectedTestIds);
        List<ExportedTestRef> exportedTests = testRepository.findAllById(affectedTestIds).stream()
                .filter(t -> exportedIds.contains(t.getId()))
                .map(t -> new ExportedTestRef(t.getId(), t.getTestTitle())).toList();
        return new RegradeResponse(graded, changed.size(),
                (int) testQuestions.values().stream().map(TestQuestion::getTestId).distinct().count(), exportedTests);
    }

    /** The single selected choice of an answer, or null when blank. */
    private static Long selected(TestAttemptAnswer answer) {
        return answer.getSelectedChoiceId();
    }

    /** Links a typed-name attempt to a student of this teacher (or unlinks with null). */
    @Transactional
    public AttemptSummaryResponse match(Long teacherId, Long attemptId, Long studentId) {
        TestAttempt attempt = requireAttempt(teacherId, attemptId);
        if (attempt.getStudentId() != null) {
            throw ApiException.badRequest("Bài của học viên đăng nhập đã gắn sẵn với học viên");
        }
        if (studentId != null && !teacherStudentRepository.existsByTeacherIdAndStudentId(teacherId, studentId)) {
            throw ApiException.notFound("học viên");
        }
        attempt.setMatchedStudentId(studentId);
        attempt.setMatchedByUserId(studentId == null ? null : teacherId);
        return attemptSummaries(attempt.getTestId(), List.of(attempt)).getFirst();
    }

    /**
     * Writes each student's best graded attempt on the 10-point scale into a grade column of a component of an
     * assigned class. A class keeps one column per test: when the test was already exported the column is updated
     * (409 if it sits in a different component); otherwise a column is created or the single empty one is filled.
     * Attempts not linked to an enrolled student are skipped.
     */
    @Transactional
    public ExportToGradebookResponse exportToGradebook(Long teacherId, Long testId, ExportToGradebookRequest request) {
        Test test = requireTest(teacherId, testId);
        GradeComponent component = componentRepository.findById(request.componentId())
                .filter(c -> c.getTeacherId().equals(teacherId) && c.getDeletedAt() == null)
                .orElseThrow(() -> ApiException.notFound("đầu điểm"));
        if (!TestTakingService.assignedClasses(test).contains(component.getClassId())) {
            throw ApiException.badRequest("Đầu điểm phải thuộc lớp được giao bài kiểm tra");
        }
        BigDecimal max = maxScore(testId);
        Map<Long, BigDecimal> best = new HashMap<>();
        int skipped = 0;
        for (TestAttempt a : attemptRepository.findByTestIdOrderByStartedAtDesc(testId)) {
            if (a.getAttemptStatus() != TestAttempt.Status.GRADED) {
                continue;
            }
            if (a.effectiveStudentId() == null) {
                skipped++;
                continue;
            }
            BigDecimal score = GradingEngine.outOf10(a.getTotalScore(), max);
            if (test.getScorePolicy() == Test.ScorePolicy.LATEST) {
                best.putIfAbsent(a.effectiveStudentId(), score); // attempts are newest first
            } else {
                best.merge(a.effectiveStudentId(), score, BigDecimal::max);
            }
        }
        Map<Long, Long> enrollmentByStudent = enrollmentRepository.findByClassIdAndDeletedAtIsNull(component.getClassId()).stream()
                .collect(Collectors.toMap(ClassEnrollment::getStudentId, ClassEnrollment::getId, (x, y) -> x));
        String name = blankToNull(request.itemName()) != null ? request.itemName().trim() : test.getTestTitle();
        name = name.length() > 100 ? name.substring(0, 100) : name;
        LocalDate assessedOn = request.assessedOn() != null ? request.assessedOn() : LocalDate.now(properties.zoneId());
        // One column per (class, test): a column already holding this test is updated in place (newest one if old data has duplicates).
        List<GradeItem> exported = gradeItemRepository.findExported(component.getClassId(), testId);
        GradeItem target;
        boolean updatedExisting = !exported.isEmpty();
        if (updatedExisting) {
            target = exported.getFirst();
            if (!target.getComponentId().equals(component.getId())) {
                String otherComponent = componentRepository.findById(target.getComponentId()).map(GradeComponent::getComponentName)
                        .orElse("");
                throw ApiException.conflict("Bài này đã được chuyển vào cột '" + target.getItemName() + "' của đầu điểm '"
                        + otherComponent + "'. Chọn đầu điểm đó để cập nhật, hoặc xoá cột cũ trong bảng điểm trước.");
            }
            if (blankToNull(request.itemName()) != null) {
                target.setItemName(name);
            }
        } else {
            // A new component starts with one empty column: fill that one instead of adding a second.
            List<GradeItem> existing = gradeItemRepository.findByComponentIdAndDeletedAtIsNull(component.getId());
            if (existing.size() == 1 && gradeItemScoreRepository.findByGradeItemIdIn(List.of(existing.getFirst().getId())).isEmpty()) {
                target = existing.getFirst();
                target.setItemName(name);
                target.setAssessedOn(assessedOn);
            } else {
                ItemResponse created = gradebookService.addItem(teacherId, component.getId(), new ItemRequest(name, assessedOn));
                target = gradeItemRepository.findById(created.id()).orElseThrow();
            }
            target.setSourceTestId(testId);
        }
        gradeItemRepository.flush();
        Long itemId = target.getId();
        List<ScoreItem> scores = new ArrayList<>();
        best.forEach((studentId, score) -> {
            Long enrollmentId = enrollmentByStudent.get(studentId);
            if (enrollmentId == null) {
                return;
            }
            scores.add(new ScoreItem(itemId, enrollmentId, score.setScale(2, RoundingMode.HALF_UP)));
        });
        skipped += best.size() - scores.size();
        if (!scores.isEmpty()) {
            gradebookService.saveScores(teacherId, component.getClassId(), new SaveScoresRequest(scores));
        }
        auditLogService.record(teacherId, teacherId, "TEST_EXPORTED_TO_GRADEBOOK", "tests", testId, null,
                Map.of("gradeItemId", itemId, "scores", scores.size(), "updatedExisting", updatedExisting));
        return new ExportToGradebookResponse(itemId, scores.size(), skipped, updatedExisting);
    }

    /**
     * Gradebook columns (one per class) currently holding this test's exported scores, with the time of the latest
     * export taken from the audit log (null when unknown). 404 if the test belongs to another teacher.
     */
    @Transactional(readOnly = true)
    public List<GradebookExportResponse> gradebookExports(Long teacherId, Long testId) {
        requireTest(teacherId, testId);
        return jdbc.sql("""
                select gi.id, gi.class_id, c.class_name, gi.component_id, gc.component_name, gi.item_name,
                       (select max(a.created_at) from platform.audit_logs a
                        where a.entity_table = 'tests' and a.entity_id = gi.source_test_id
                          and a.action_name = 'TEST_EXPORTED_TO_GRADEBOOK' and a.teacher_id = ?
                          and (a.new_values ->> 'gradeItemId')::bigint = gi.id) as exported_at
                from learning.grade_items gi
                join learning.grade_components gc on gc.id = gi.component_id and gc.deleted_at is null
                join classroom.classes c on c.id = gi.class_id and c.teacher_id = ?
                where gi.source_test_id = ? and gi.deleted_at is null
                order by c.class_name, gi.id desc
                """)
                .params(teacherId, teacherId, testId)
                .query((rs, n) -> {
                    java.sql.Timestamp at = rs.getTimestamp("exported_at");
                    return new GradebookExportResponse(rs.getLong("class_id"), rs.getString("class_name"),
                            rs.getLong("component_id"), rs.getString("component_name"), rs.getLong("id"),
                            rs.getString("item_name"), at == null ? null : at.toInstant());
                }).list();
    }

    /**
     * Runs the name auto-match over the submitted, still unlinked anonymous attempts of a test (also re-tries attempts
     * the teacher un-linked, since the teacher asked for it). Attempts linked by hand are never touched. 404 if the
     * test belongs to another teacher.
     */
    @Transactional
    public AutoMatchResponse autoMatchAttempts(Long teacherId, Long testId) {
        Test test = requireTest(teacherId, testId);
        int matched = 0;
        int unmatched = 0;
        for (TestAttempt attempt : attemptRepository.findByTestIdOrderByStartedAtDesc(testId)) {
            if (attempt.getStudentId() != null || attempt.getMatchedStudentId() != null
                    || attempt.getAttemptStatus() != TestAttempt.Status.GRADED) {
                continue;
            }
            if (attemptAutoMatcher.tryMatch(test, attempt)) {
                matched++;
            } else {
                unmatched++;
            }
        }
        return new AutoMatchResponse(matched, unmatched);
    }

    /**
     * Test statistics: attempt counts, average/highest score out of 10 and per-question answered/correct/average
     * points.
     */
    @Transactional(readOnly = true)
    public TestStatsResponse stats(Long teacherId, Long testId) {
        requireTest(teacherId, testId);
        BigDecimal max = maxScore(testId);
        List<TestAttempt> attempts = attemptRepository.findByTestIdOrderByStartedAtDesc(testId).stream()
                .filter(a -> a.getAttemptStatus() != TestAttempt.Status.IN_PROGRESS).toList();
        List<BigDecimal> scores = attempts.stream().filter(a -> a.getAttemptStatus() == TestAttempt.Status.GRADED)
                .map(a -> GradingEngine.outOf10(a.getTotalScore(), max)).filter(Objects::nonNull).toList();
        BigDecimal average = scores.isEmpty() ? null : scores.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(BigDecimal.valueOf(scores.size()), 2, RoundingMode.HALF_UP);
        List<TestQuestion> testQuestions = testQuestionRepository.findByTestIdOrderByDisplayOrderAscIdAsc(testId);
        Map<Long, Question> questions = questionRepository.findByIdIn(testQuestions.stream().map(TestQuestion::getQuestionId).toList())
                .stream().collect(Collectors.toMap(Question::getId, Function.identity()));
        Map<Long, List<QuestionChoice>> choices = mapper.choices(questions.keySet());
        Map<Long, List<TestAttemptAnswer>> byQuestion = answerRepository.findByAttemptIdIn(attempts.stream().map(TestAttempt::getId).toList())
                .stream().collect(Collectors.groupingBy(TestAttemptAnswer::getTestQuestionId));
        List<QuestionStat> questionStats = new ArrayList<>();
        int number = 1;
        for (TestQuestion tq : testQuestions) {
            List<TestAttemptAnswer> answers = byQuestion.getOrDefault(tq.getId(), List.of());
            List<BigDecimal> points = answers.stream().map(TestAttemptAnswer::getAwardedPoints).filter(Objects::nonNull).toList();
            Question q = questions.get(tq.getQuestionId());
            List<QuestionChoice> own = choices.getOrDefault(q.getId(), List.of());
            List<ChoiceStat> choiceStats = new ArrayList<>();
            for (int i = 0; i < own.size(); i++) {
                QuestionChoice c = own.get(i);
                choiceStats.add(new ChoiceStat(c.getId(), String.valueOf((char) ('A' + i)), c.getChoiceContent(), c.isCorrect(),
                        answers.stream().filter(a -> c.getId().equals(a.getSelectedChoiceId())).count()));
            }
            questionStats.add(new QuestionStat(number++, q.getId(), q.getQuestionContent(), tq.getPoints(),
                    answers.stream().filter(a -> a.getSelectedChoiceId() != null).count(),
                    answers.stream().filter(a -> Boolean.TRUE.equals(a.getCorrect())).count(),
                    points.isEmpty() ? null : points.stream().reduce(BigDecimal.ZERO, BigDecimal::add)
                            .divide(BigDecimal.valueOf(points.size()), 2, RoundingMode.HALF_UP), choiceStats));
        }
        List<Long> distribution = new ArrayList<>(java.util.Collections.nCopies(10, 0L));
        for (BigDecimal score : scores) {
            int bucket = Math.min(9, score.intValue());
            distribution.set(bucket, distribution.get(bucket) + 1);
        }
        Test test = requireTest(teacherId, testId);
        long assigned = assignedStudentIds(test).size();
        long submitted = attempts.stream().map(TestAttempt::effectiveStudentId).filter(Objects::nonNull).distinct().count();
        return new TestStatsResponse(attempts.size(), scores.size(), average,
                scores.stream().max(Comparator.naturalOrder()).orElse(null),
                scores.stream().min(Comparator.naturalOrder()).orElse(null), questionStats, distribution, assigned, submitted,
                assigned == 0 ? null : (int) Math.min(100, Math.round(submitted * 100.0 / assigned)));
    }

    /**
     * Numbers for the top of the test list: tests by state, submitted attempts this and last month, average score out
     * of 10 over all graded attempts, and the size of the question bank (and how many questions lack an answer key).
     */
    @Transactional(readOnly = true)
    public TestsOverviewResponse overview(Long teacherId) {
        List<Test> tests = testRepository.findByTeacherIdAndDeletedAtIsNullOrderByCreatedAtDesc(teacherId);
        Instant now = Instant.now();
        java.time.ZoneId zone = properties.zoneId();
        java.time.LocalDate firstOfMonth = java.time.LocalDate.now(zone).withDayOfMonth(1);
        Instant thisMonth = firstOfMonth.atStartOfDay(zone).toInstant();
        Instant lastMonth = firstOfMonth.minusMonths(1).atStartOfDay(zone).toInstant();
        Map<String, Object> counts = jdbc.sql("""
                        select count(*) filter (where a.submitted_at >= ?) as this_month,
                               count(*) filter (where a.submitted_at >= ? and a.submitted_at < ?) as last_month,
                               round(avg(case when a.attempt_status = 'GRADED' and m.max_score > 0
                                              then least(10, a.total_score * 10 / m.max_score) end), 2) as average
                        from learning.test_attempts a
                        join learning.tests t on t.id = a.test_id and t.teacher_id = ? and t.deleted_at is null
                        left join (select tq.test_id, sum(tq.points) as max_score from learning.test_questions tq
                                   join learning.tests tt on tt.id = tq.test_id and tt.teacher_id = ?
                                   group by tq.test_id) m
                               on m.test_id = a.test_id
                        where a.attempt_status <> 'IN_PROGRESS'
                        """).params(java.sql.Timestamp.from(thisMonth), java.sql.Timestamp.from(lastMonth),
                        java.sql.Timestamp.from(thisMonth), teacherId, teacherId)
                .query().singleRow();
        Map<String, Object> bank = jdbc.sql("""
                        select count(*) as total,
                               count(*) filter (where not exists (select 1 from learning.question_choices c
                                                                  where c.question_id = q.id and c.is_correct)) as missing
                        from learning.questions q where q.teacher_id = ? and q.deleted_at is null
                        """).param(teacherId).query().singleRow();
        return new TestsOverviewResponse(tests.size(), tests.stream().filter(t -> t.isOpenAt(now)).count(),
                tests.stream().filter(t -> t.getTestStatus() == Test.Status.CLOSED).count(),
                tests.stream().filter(t -> t.getTestStatus() == Test.Status.DRAFT).count(),
                ((Number) counts.get("this_month")).longValue(), ((Number) counts.get("last_month")).longValue(),
                (BigDecimal) counts.get("average"), ((Number) bank.get("total")).longValue(),
                ((Number) bank.get("missing")).longValue());
    }

    /** Excel list of all attempts of one of the teacher's tests (taker, student, times, duration, status, scores). */
    @Transactional(readOnly = true)
    public byte[] exportAttempts(Long teacherId, Long testId) {
        java.time.format.DateTimeFormatter format = java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
                .withZone(properties.zoneId());
        return ExcelKit.table("Bài làm", List.of(
                new ExcelKit.Column<AttemptSummaryResponse>("Người làm", 24, AttemptSummaryResponse::takerName),
                new ExcelKit.Column<AttemptSummaryResponse>("Học viên", 24, AttemptSummaryResponse::studentName),
                new ExcelKit.Column<AttemptSummaryResponse>("Bắt đầu", 18, a -> a.startedAt() == null ? null : format.format(a.startedAt())),
                new ExcelKit.Column<AttemptSummaryResponse>("Nộp lúc", 18, a -> a.submittedAt() == null ? null : format.format(a.submittedAt())),
                new ExcelKit.Column<AttemptSummaryResponse>("Thời gian (phút)", 14,
                        a -> a.durationSeconds() == null ? null : Math.round(a.durationSeconds() / 6.0) / 10.0),
                new ExcelKit.Column<AttemptSummaryResponse>("Trạng thái", 16, a -> switch (a.status()) {
                    case IN_PROGRESS -> "Đang làm";
                    case SUBMITTED -> "Đã nộp";
                    case GRADED -> "Đã chấm";
                    case EXPIRED -> "Hết hạn";
                }),
                new ExcelKit.Column<AttemptSummaryResponse>("Điểm", 10, AttemptSummaryResponse::totalScore),
                new ExcelKit.Column<AttemptSummaryResponse>("Điểm tối đa", 12, AttemptSummaryResponse::maxScore),
                new ExcelKit.Column<AttemptSummaryResponse>("Thang 10", 10, AttemptSummaryResponse::scoreOutOf10)),
                attempts(teacherId, testId));
    }

    /** Distinct current (not withdrawn) students of every class the test is given to. */
    private java.util.Set<Long> assignedStudentIds(Test test) {
        return TestTakingService.assignedClasses(test).stream()
                .flatMap(classId -> enrollmentRepository.findCurrentByClassId(classId).stream())
                .map(ClassEnrollment::getStudentId).collect(Collectors.toSet());
    }

    // ----- helpers -----

    /**
     * Summaries with class name, question count, total points, submitted attempt count, questions without an answer key
     * and whether the test is open now.
     */
    private List<TestSummaryResponse> summaries(List<Test> tests) {
        if (tests.isEmpty()) {
            return List.of();
        }
        List<Long> ids = tests.stream().map(Test::getId).toList();
        Map<Long, List<TestQuestion>> questions = testQuestionRepository.findByTestIdIn(ids).stream()
                .collect(Collectors.groupingBy(TestQuestion::getTestId));
        Map<Long, List<TestAttempt>> attempts = attemptRepository.findByTestIdIn(ids).stream()
                .collect(Collectors.groupingBy(TestAttempt::getTestId));
        Map<Long, String> classNames = classroomRepository.findAllById(tests.stream()
                        .flatMap(t -> TestTakingService.assignedClasses(t).stream()).distinct().toList())
                .stream().collect(Collectors.toMap(Classroom::getId, Classroom::getClassName));
        Set<Long> answered = choiceRepository.findAnsweredQuestionIds(questions.values().stream().flatMap(List::stream)
                .map(TestQuestion::getQuestionId).distinct().toList());
        Instant now = Instant.now();
        return tests.stream().map(t -> {
            List<TestQuestion> tq = questions.getOrDefault(t.getId(), List.of());
            List<TestAttempt> ta = attempts.getOrDefault(t.getId(), List.of());
            List<Long> classIds = List.copyOf(TestTakingService.assignedClasses(t));
            return new TestSummaryResponse(t.getId(), t.getTestTitle(), t.getClassId(), classNames.get(t.getClassId()),
                    t.getTestStatus(), t.getDurationMinutes(), t.getOpensAt(), t.getClosesAt(), t.isRequiresLogin(), tq.size(),
                    tq.stream().map(TestQuestion::getPoints).reduce(BigDecimal.ZERO, BigDecimal::add),
                    ta.stream().filter(a -> a.getAttemptStatus() != TestAttempt.Status.IN_PROGRESS).count(),
                    (int) tq.stream().filter(q -> !answered.contains(q.getQuestionId())).count(),
                    t.isOpenAt(now), t.getCreatedAt(), classIds, classIds.stream().map(classNames::get).toList(),
                    assignedStudentIds(t).size(),
                    ta.stream().filter(a -> a.getAttemptStatus() != TestAttempt.Status.IN_PROGRESS)
                            .map(TestAttempt::effectiveStudentId).filter(Objects::nonNull).distinct().count());
        }).toList();
    }

    /** Maps attempts to summaries with student names, scores (raw and out of 10) and correct answer counts. */
    private List<AttemptSummaryResponse> attemptSummaries(Long testId, List<TestAttempt> attempts) {
        BigDecimal max = maxScore(testId);
        int questionCount = testQuestionRepository.findByTestIdOrderByDisplayOrderAscIdAsc(testId).size();
        Map<Long, String> names = studentRepository.findAllById(attempts.stream().map(TestAttempt::effectiveStudentId)
                        .filter(Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(Student::getId, Student::getDisplayName));
        Map<Long, Long> correct = answerRepository.findByAttemptIdIn(attempts.stream().map(TestAttempt::getId).toList()).stream()
                .filter(a -> Boolean.TRUE.equals(a.getCorrect()))
                .collect(Collectors.groupingBy(TestAttemptAnswer::getAttemptId, Collectors.counting()));
        return attempts.stream().map(a -> new AttemptSummaryResponse(a.getId(), a.getTakerName(), a.effectiveStudentId(),
                names.get(a.effectiveStudentId()), a.getStudentId() == null, a.getAttemptStatus(), a.getStartedAt(),
                a.getSubmittedAt(), a.getTotalScore(), max, GradingEngine.outOf10(a.getTotalScore(), max),
                correct.getOrDefault(a.getId(), 0L).intValue(), questionCount,
                a.getSubmittedAt() == null ? null : java.time.Duration.between(a.getStartedAt(), a.getSubmittedAt()).getSeconds(),
                a.getStudentId() == null && a.getMatchedStudentId() != null && a.getMatchedByUserId() == null))
                .toList();
    }

    /** Maximum score of the test (sum of question points). */
    private BigDecimal maxScore(Long testId) {
        return testQuestionRepository.findByTestIdOrderByDisplayOrderAscIdAsc(testId).stream()
                .map(TestQuestion::getPoints).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Loads a test owned by the teacher; 404 otherwise. */
    private Test requireTest(Long teacherId, Long testId) {
        return testRepository.findByIdAndTeacherIdAndDeletedAtIsNull(testId, teacherId)
                .orElseThrow(() -> ApiException.notFound("bài kiểm tra"));
    }

    /** Questions can change until somebody has started the test. */
    private Test requireEditable(Long teacherId, Long testId) {
        Test test = requireTest(teacherId, testId);
        if (!attemptRepository.findByTestIdOrderByStartedAtDesc(testId).isEmpty()) {
            throw ApiException.badRequest("Bài đã có người làm, không thể thay đổi câu hỏi. Hãy nhân bản sang bài mới.");
        }
        return test;
    }

    /** Loads an attempt whose test belongs to the teacher; 404 otherwise. */
    private TestAttempt requireAttempt(Long teacherId, Long attemptId) {
        TestAttempt attempt = attemptRepository.findById(attemptId).orElseThrow(() -> ApiException.notFound("bài làm"));
        requireTest(teacherId, attempt.getTestId());
        return attempt;
    }

    /** Copy of a test (settings + questions) so a used test can be edited as a new one. */
    @Transactional
    public TestDetailResponse duplicate(Long teacherId, Long testId) {
        Test source = requireTest(teacherId, testId);
        Test copy = new Test();
        copy.setTeacherId(teacherId);
        copy.setClassId(source.getClassId());
        copy.setTestTitle((source.getTestTitle() + " (bản sao)").length() > 200 ? source.getTestTitle() : source.getTestTitle() + " (bản sao)");
        copy.setTestDescription(source.getTestDescription());
        copy.setDurationMinutes(source.getDurationMinutes());
        copy.setRequiresLogin(source.isRequiresLogin());
        copy.setMaxAttemptsPerTaker(source.getMaxAttemptsPerTaker());
        copy.setResultVisibility(source.getResultVisibility());
        copy.getClassIds().addAll(source.getClassIds());
        copy.setShuffleQuestions(source.isShuffleQuestions());
        copy.setShuffleChoices(source.isShuffleChoices());
        copy.setScorePolicy(source.getScorePolicy());
        testRepository.save(copy);
        for (TestQuestion tq : testQuestionRepository.findByTestIdOrderByDisplayOrderAscIdAsc(testId)) {
            TestQuestion c = new TestQuestion();
            c.setTestId(copy.getId());
            c.setQuestionId(tq.getQuestionId());
            c.setPoints(tq.getPoints());
            c.setDisplayOrder(tq.getDisplayOrder());
            testQuestionRepository.save(c);
        }
        for (TestGenerationRule rule : ruleRepository.findByTestId(testId)) {
            TestGenerationRule r = new TestGenerationRule();
            r.setTestId(copy.getId());
            r.setPartitionId(rule.getPartitionId());
            r.setDifficultyLevel(rule.getDifficultyLevel());
            r.setIncludeChildren(rule.isIncludeChildren());
            r.setQuestionCount(rule.getQuestionCount());
            ruleRepository.save(r);
        }
        return test(teacherId, copy.getId());
    }

    /** Trimmed value, or null when blank. */
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
