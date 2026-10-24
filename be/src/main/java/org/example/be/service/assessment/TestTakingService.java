package org.example.be.service.assessment;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.dto.assessment.AssessmentDtos.AttemptResultResponse;
import org.example.be.dto.assessment.AssessmentDtos.AttemptSessionResponse;
import org.example.be.dto.assessment.AssessmentDtos.ChoiceResponse;
import org.example.be.dto.assessment.AssessmentDtos.ResultQuestion;
import org.example.be.dto.assessment.AssessmentDtos.SaveAnswerRequest;
import org.example.be.dto.assessment.AssessmentDtos.StartByLinkRequest;
import org.example.be.dto.assessment.AssessmentDtos.StudentTestResponse;
import org.example.be.dto.assessment.AssessmentDtos.TakeChoice;
import org.example.be.dto.assessment.AssessmentDtos.TakeQuestion;
import org.example.be.dto.assessment.AssessmentDtos.TestEntryResponse;
import org.example.be.entity.assessment.Question;
import org.example.be.entity.assessment.QuestionChoice;
import org.example.be.entity.assessment.Test;
import org.example.be.entity.assessment.TestAttempt;
import org.example.be.entity.assessment.TestAttemptAnswer;
import org.example.be.entity.assessment.TestQuestion;
import org.example.be.entity.assessment.TestShareLink;
import org.example.be.repository.assessment.QuestionRepository;
import org.example.be.repository.assessment.TestAttemptAnswerRepository;
import org.example.be.repository.assessment.TestAttemptRepository;
import org.example.be.repository.assessment.TestQuestionRepository;
import org.example.be.repository.assessment.TestRepository;
import org.example.be.repository.assessment.TestShareLinkRepository;
import org.example.be.entity.classroom.ClassEnrollment;
import org.example.be.entity.classroom.Classroom;
import org.example.be.repository.classroom.ClassEnrollmentRepository;
import org.example.be.repository.classroom.ClassroomRepository;
import org.example.be.exception.ApiException;
import org.example.be.util.SecureTokens;
import org.example.be.util.SlidingWindowLimiter;
import org.example.be.entity.user.Student;
import org.example.be.entity.user.TeacherProfile;
import org.example.be.repository.user.StudentRepository;
import org.example.be.repository.user.TeacherProfileRepository;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Taking a test: by link + passcode + typed name (no account), or as a logged-in student of the class.
 * The attempt token is the only credential of an attempt; correct answers never reach the browser before submit.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TestTakingService {

    /** Saves and submits are accepted this long after the deadline (network delays). */
    private static final long GRACE_SECONDS = 30;
    private static final int MAX_PASSCODE_FAILURES_PER_CLIENT = 10;
    private static final int MAX_PASSCODE_FAILURES_PER_LINK = 500;
    private static final Duration PASSCODE_WINDOW = Duration.ofMinutes(15);
    /** A test without any time limit can be resumed by link only this long after the attempt started. */
    private static final Duration RESUME_WINDOW_UNTIMED = Duration.ofHours(3);

    private final TestRepository testRepository;
    private final TestQuestionRepository testQuestionRepository;
    private final TestShareLinkRepository shareLinkRepository;
    private final TestAttemptRepository attemptRepository;
    private final TestAttemptAnswerRepository answerRepository;
    private final QuestionRepository questionRepository;
    private final QuestionMapper mapper;
    private final StudentRepository studentRepository;
    private final TeacherProfileRepository teacherProfileRepository;
    private final ClassEnrollmentRepository enrollmentRepository;
    private final ClassroomRepository classroomRepository;
    private final PasswordEncoder passwordEncoder;
    private final AttemptAutoMatcher attemptAutoMatcher;
    private final SlidingWindowLimiter limiter;

    // ----- entry -----

    /** Public entry info of a link test (title, teacher, timing, question count, open state); 404 for revoked links. */
    @Transactional(readOnly = true)
    public TestEntryResponse entry(String rawLinkToken) {
        TestShareLink link = requireLink(rawLinkToken);
        Test test = testRepository.findById(link.getTestId()).filter(t -> t.getDeletedAt() == null)
                .orElseThrow(() -> ApiException.notFound("bài kiểm tra"));
        String teacherName = teacherProfileRepository.findById(test.getTeacherId()).map(TeacherProfile::getFullName).orElse(null);
        long questionCount = testQuestionRepository.findByTestIdOrderByDisplayOrderAscIdAsc(test.getId()).size();
        return new TestEntryResponse(test.getTestTitle(), test.getTestDescription(), teacherName, test.getDurationMinutes(),
                test.getOpensAt(), test.getClosesAt(), questionCount, test.isOpenAt(Instant.now()), test.isRequiresLogin(),
                Instant.now());
    }

    /**
     * Starts a link attempt: the test must be open and not login-only, the passcode must match. An unfinished anonymous
     * attempt of the same test under the same name (case-insensitive) that is still within its time is resumed with a
     * rotated token (the old browser loses it) and does not use another attempt; overdue ones are submitted
     * automatically and count as used. Otherwise the name must have attempts left and a new attempt starts.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public AttemptSessionResponse startByLink(String rawLinkToken, StartByLinkRequest request, String clientIp) {
        TestShareLink link = requireLink(rawLinkToken);
        Test test = requireOpen(link.getTestId());
        if (test.isRequiresLogin()) {
            throw new ApiException(HttpStatus.FORBIDDEN, "Bài kiểm tra này yêu cầu đăng nhập tài khoản học viên");
        }
        checkPasscode(link, request.passcode(), clientIp);
        String name = AttemptAutoMatcher.cleanName(request.takerName());
        if (name.isEmpty()) {
            throw ApiException.badRequest("Vui lòng nhập họ tên");
        }
        String nameKey = AttemptAutoMatcher.normalizeName(name);
        Instant now = Instant.now();
        TestAttempt resumable = null;
        for (TestAttempt unfinished : attemptRepository.findInProgressByTestAndName(test.getId(), nameKey)) {
            if (resumable == null && isResumableByLink(test, unfinished, now)) {
                resumable = unfinished;
            } else if (!isResumableByLink(test, unfinished, now)) {
                finalizeAttempt(unfinished, test);
            }
        }
        if (resumable != null) {
            String raw = SecureTokens.randomUrlToken(); // the previous browser loses its session: rotate
            resumable.setAttemptTokenHash(SecureTokens.sha256Hex(raw));
            log.info("Link attempt {} resumed", resumable.getId());
            return session(test, resumable, raw, true);
        }
        Long matchedStudentId = attemptAutoMatcher.findUniqueStudent(test, name);
        if (attemptRepository.countByTestAndName(test.getId(), nameKey, matchedStudentId) >= test.getMaxAttemptsPerTaker()) {
            throw ApiException.badRequest("Tên này đã dùng hết " + test.getMaxAttemptsPerTaker() + " lượt làm bài");
        }
        return createAttempt(test, link.getId(), null, name);
    }

    /** Same as {@link #startByLink(String, StartByLinkRequest, String)} for callers without a client address (seed data). */
    @Transactional(noRollbackFor = ApiException.class)
    public AttemptSessionResponse startByLink(String rawLinkToken, StartByLinkRequest request) {
        return startByLink(rawLinkToken, request, "local");
    }

    /** Logged-in student of the test's class; resumes an unfinished attempt instead of starting a new one. */
    @Transactional
    public AttemptSessionResponse startForStudent(Long userId, Long testId) {
        Student student = studentRepository.findByUserId(userId).orElseThrow(() -> ApiException.notFound("hồ sơ học viên"));
        Test test = requireOpen(testId);
        if (assignedClasses(test).stream().noneMatch(classId -> enrollmentRepository.findCurrent(classId, student.getId()).isPresent())) {
            throw ApiException.notFound("bài kiểm tra");
        }
        TestAttempt unfinished = attemptRepository.findByTestIdOrderByStartedAtDesc(testId).stream()
                .filter(a -> student.getId().equals(a.getStudentId()) && a.getAttemptStatus() == TestAttempt.Status.IN_PROGRESS)
                .findFirst().orElse(null);
        if (unfinished != null && !isPastDeadline(unfinished, Instant.now())) {
            String raw = SecureTokens.randomUrlToken(); // the old token lives only in the other browser: rotate
            unfinished.setAttemptTokenHash(SecureTokens.sha256Hex(raw));
            return session(test, unfinished, raw, true);
        }
        if (unfinished != null) {
            finalizeAttempt(unfinished, test);
        }
        if (attemptRepository.countByTestIdAndStudentId(testId, student.getId()) >= test.getMaxAttemptsPerTaker()) {
            throw ApiException.badRequest("Bạn đã dùng hết " + test.getMaxAttemptsPerTaker() + " lượt làm bài");
        }
        return createAttempt(test, null, student.getId(), student.getDisplayName());
    }

    /**
     * Published/closed tests of the student's current classes with last attempt status, visible score and whether a new
     * attempt can start.
     */
    @Transactional(readOnly = true)
    public List<StudentTestResponse> studentTests(Long userId) {
        Student student = studentRepository.findByUserId(userId).orElseThrow(() -> ApiException.notFound("hồ sơ học viên"));
        List<ClassEnrollment> enrollments = enrollmentRepository.findByStudentIdAndDeletedAtIsNull(student.getId()).stream()
                .filter(e -> e.getEnrollmentStatus() != ClassEnrollment.Status.WITHDRAWN).toList();
        if (enrollments.isEmpty()) {
            return List.of();
        }
        Map<Long, Classroom> classes = classroomRepository.findAllById(enrollments.stream().map(ClassEnrollment::getClassId).toList())
                .stream().collect(Collectors.toMap(Classroom::getId, Function.identity()));
        List<Test> tests = testRepository.findAssignedToClasses(classes.keySet(), List.of(Test.Status.PUBLISHED, Test.Status.CLOSED));
        Map<Long, List<TestAttempt>> attempts = attemptRepository.findForStudent(student.getId()).stream()
                .collect(Collectors.groupingBy(TestAttempt::getTestId));
        Map<Long, List<TestQuestion>> questionsByTest = questionsByTest(tests.stream().map(Test::getId).toList());
        Instant now = Instant.now();
        return tests.stream().map(t -> {
            List<TestAttempt> mine = attempts.getOrDefault(t.getId(), List.of()).stream()
                    .sorted(Comparator.comparing(TestAttempt::getStartedAt).reversed()).toList();
            TestAttempt last = mine.isEmpty() ? null : mine.getFirst();
            List<TestQuestion> questions = questionsByTest.getOrDefault(t.getId(), List.of());
            BigDecimal maxScore = questions.stream().map(TestQuestion::getPoints).reduce(BigDecimal.ZERO, BigDecimal::add);
            boolean resumable = last != null && last.getAttemptStatus() == TestAttempt.Status.IN_PROGRESS && !isPastDeadline(last, now);
            boolean canStart = t.isOpenAt(now) && (resumable || mine.size() < t.getMaxAttemptsPerTaker());
            BigDecimal score = last != null && last.getAttemptStatus() != TestAttempt.Status.IN_PROGRESS
                    && t.getResultVisibility() != Test.ResultVisibility.HIDDEN
                    ? GradingEngine.outOf10(last.getTotalScore(), maxScore) : null;
            Classroom c = assignedClasses(t).stream().map(classes::get).filter(java.util.Objects::nonNull).findFirst().orElseThrow();
            String teacherName = teacherProfileRepository.findById(t.getTeacherId()).map(TeacherProfile::getFullName).orElse(null);
            return new StudentTestResponse(t.getId(), t.getTestTitle(), c.getClassName(), teacherName, t.getDurationMinutes(),
                    t.getOpensAt(), t.getClosesAt(), t.isOpenAt(now), mine.size(), t.getMaxAttemptsPerTaker(),
                    last != null ? last.getId() : null, last != null ? last.getAttemptStatus() : null, score, canStart,
                    t.getScorePolicy(), questions.size(), resumable);
        }).toList();
    }

    // ----- attempt session (token) -----

    /** Attempt session by token; an overdue in-progress attempt is submitted automatically first. */
    @Transactional
    public AttemptSessionResponse session(String rawAttemptToken) {
        TestAttempt attempt = requireAttemptLocked(rawAttemptToken);
        Test test = testRepository.findById(attempt.getTestId()).orElseThrow();
        if (attempt.getAttemptStatus() == TestAttempt.Status.IN_PROGRESS && isPastDeadline(attempt, Instant.now())) {
            finalizeAttempt(attempt, test);
        }
        return session(test, attempt, null, false);
    }

    /** Autosaves the chosen option of one question while the attempt is in progress (null clears the answer). */
    @Transactional
    public void saveAnswer(String rawAttemptToken, SaveAnswerRequest request) {
        TestAttempt attempt = requireAttemptLocked(rawAttemptToken);
        Test test = testRepository.findById(attempt.getTestId()).orElseThrow();
        requireInProgress(attempt, test);
        TestQuestion testQuestion = testQuestionRepository.findById(request.testQuestionId())
                .filter(tq -> tq.getTestId().equals(attempt.getTestId()))
                .orElseThrow(() -> ApiException.notFound("câu hỏi"));
        TestAttemptAnswer answer = answerRepository.findByAttemptIdAndTestQuestionId(attempt.getId(), testQuestion.getId())
                .orElseGet(() -> {
                    TestAttemptAnswer created = new TestAttemptAnswer();
                    created.setAttemptId(attempt.getId());
                    created.setTestQuestionId(testQuestion.getId());
                    return created;
                });
        if (request.choiceId() != null) {
            boolean allowed = mapper.choices(List.of(testQuestion.getQuestionId())).getOrDefault(testQuestion.getQuestionId(), List.of())
                    .stream().anyMatch(c -> c.getId().equals(request.choiceId()));
            if (!allowed) {
                throw ApiException.badRequest("Lựa chọn không hợp lệ");
            }
        }
        answer.setSelectedChoiceId(request.choiceId());
        answerRepository.save(answer);
    }

    /** Submits an in-progress attempt (grading it) and returns the result; submitting twice just returns the result. */
    @Transactional
    public AttemptResultResponse submit(String rawAttemptToken) {
        // Locked read: if a concurrent close/job already finalized it, the status seen here is GRADED and we only return the result.
        TestAttempt attempt = requireAttemptLocked(rawAttemptToken);
        Test test = testRepository.findById(attempt.getTestId()).orElseThrow();
        if (attempt.getAttemptStatus() == TestAttempt.Status.IN_PROGRESS) {
            finalizeAttempt(attempt, test);
        }
        return result(test, attempt);
    }

    /** Result of the attempt identified by its token. */
    @Transactional(readOnly = true)
    public AttemptResultResponse result(String rawAttemptToken) {
        TestAttempt attempt = requireAttempt(rawAttemptToken);
        return result(testRepository.findById(attempt.getTestId()).orElseThrow(), attempt);
    }

    /** A student's own result (portal history), including attempts the teacher matched to them. */
    @Transactional(readOnly = true)
    public AttemptResultResponse resultForStudent(Long userId, Long attemptId) {
        Student student = studentRepository.findByUserId(userId).orElseThrow(() -> ApiException.notFound("hồ sơ học viên"));
        TestAttempt attempt = attemptRepository.findById(attemptId)
                .filter(a -> student.getId().equals(a.effectiveStudentId()))
                .orElseThrow(() -> ApiException.notFound("bài làm"));
        return result(testRepository.findById(attempt.getTestId()).orElseThrow(), attempt);
    }

    /**
     * Every minute: submit attempts whose time is up (the taker closed the browser), up to 200 per run; rows are
     * locked with SKIP LOCKED so several app instances never grade the same attempt twice.
     */
    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    @Transactional
    public void submitExpired() {
        for (TestAttempt attempt : attemptRepository.lockOverdueInProgress(Instant.now().minusSeconds(GRACE_SECONDS), 200)) {
            finalizeAttempt(attempt, testRepository.findById(attempt.getTestId()).orElseThrow());
        }
    }

    /**
     * Grades and submits every attempt of the test that is still in progress (rows are locked first so a concurrent
     * autosave or submit waits). Called when a test is closed or deleted so nobody can keep editing answers afterwards.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void finalizeAllInProgress(Test test) {
        for (TestAttempt attempt : attemptRepository.lockInProgressByTestId(test.getId())) {
            finalizeAttempt(attempt, test);
        }
    }

    // ----- grading -----

    /**
     * Grades every question automatically (blank = 0), marks the attempt GRADED and auto-matches an anonymous link
     * attempt to the one same-named student of the assigned classes, if any.
     */
    public void finalizeAttempt(TestAttempt attempt, Test test) {
        List<TestQuestion> testQuestions = testQuestionRepository.findByTestIdOrderByDisplayOrderAscIdAsc(test.getId());
        Map<Long, List<QuestionChoice>> choices = mapper.choices(testQuestions.stream().map(TestQuestion::getQuestionId).toList());
        Map<Long, TestAttemptAnswer> answers = answerRepository.findByAttemptId(attempt.getId()).stream()
                .collect(Collectors.toMap(TestAttemptAnswer::getTestQuestionId, Function.identity()));
        BigDecimal total = BigDecimal.ZERO;
        for (TestQuestion tq : testQuestions) {
            TestAttemptAnswer answer = answers.computeIfAbsent(tq.getId(), id -> {
                TestAttemptAnswer empty = new TestAttemptAnswer();
                empty.setAttemptId(attempt.getId());
                empty.setTestQuestionId(id);
                return empty;
            });
            GradingEngine.grade(tq, answer, choices.getOrDefault(tq.getQuestionId(), List.of()));
            answerRepository.save(answer);
            total = total.add(answer.getAwardedPoints());
        }
        attempt.setSubmittedAt(Instant.now());
        attempt.setTotalScore(total);
        attempt.setAttemptStatus(TestAttempt.Status.GRADED);
        attemptAutoMatcher.tryMatch(test, attempt);
    }

    // ----- helpers -----

    /**
     * Creates an in-progress attempt with a secret token and a deadline from the test duration (capped by the close
     * time).
     */
    private AttemptSessionResponse createAttempt(Test test, Long linkId, Long studentId, String takerName) {
        if (testQuestionRepository.findByTestIdOrderByDisplayOrderAscIdAsc(test.getId()).isEmpty()) {
            throw ApiException.badRequest("Bài kiểm tra chưa có câu hỏi");
        }
        String raw = SecureTokens.randomUrlToken();
        Instant now = Instant.now();
        TestAttempt attempt = new TestAttempt();
        attempt.setTestId(test.getId());
        attempt.setShareLinkId(linkId);
        attempt.setStudentId(studentId);
        attempt.setTakerName(takerName.length() > 100 ? takerName.substring(0, 100) : takerName);
        attempt.setAttemptTokenHash(SecureTokens.sha256Hex(raw));
        attempt.setStartedAt(now);
        Instant deadline = test.getDurationMinutes() != null ? now.plus(test.getDurationMinutes(), ChronoUnit.MINUTES) : null;
        if (test.getClosesAt() != null && (deadline == null || test.getClosesAt().isBefore(deadline))) {
            deadline = test.getClosesAt();
        }
        attempt.setDeadlineAt(deadline);
        attemptRepository.save(attempt);
        return session(test, attempt, raw, false);
    }

    /**
     * Whether an unfinished anonymous attempt may be resumed by link: not past its deadline and, for tests without any
     * time limit (no duration, no close time), started within the last {@link #RESUME_WINDOW_UNTIMED}.
     */
    private static boolean isResumableByLink(Test test, TestAttempt attempt, Instant now) {
        if (attempt.getDeadlineAt() != null) {
            return !attempt.getDeadlineAt().isBefore(now);
        }
        return test.getDurationMinutes() != null || test.getClosesAt() != null
                || attempt.getStartedAt().plus(RESUME_WINDOW_UNTIMED).isAfter(now);
    }

    /**
     * Attempt session with questions in order and saved answers; correct answers are never included and questions are
     * hidden once submitted. {@code resumed} tells the client an unfinished attempt was continued.
     */
    private AttemptSessionResponse session(Test test, TestAttempt attempt, String rawToken, boolean resumed) {
        List<TestQuestion> testQuestions = testQuestionRepository.findByTestIdOrderByDisplayOrderAscIdAsc(test.getId());
        Map<Long, Question> questions = questionRepository.findByIdIn(testQuestions.stream().map(TestQuestion::getQuestionId).toList())
                .stream().collect(Collectors.toMap(Question::getId, Function.identity()));
        Map<Long, List<QuestionChoice>> choices = mapper.choices(questions.keySet());
        Map<Long, TestAttemptAnswer> answers = answerRepository.findByAttemptId(attempt.getId()).stream()
                .collect(Collectors.toMap(TestAttemptAnswer::getTestQuestionId, Function.identity()));
        boolean inProgress = attempt.getAttemptStatus() == TestAttempt.Status.IN_PROGRESS;
        int number = 1;
        List<TakeQuestion> take = new ArrayList<>();
        for (TestQuestion tq : orderFor(test, attempt, testQuestions)) {
            Question q = questions.get(tq.getQuestionId());
            TestAttemptAnswer a = answers.get(tq.getId());
            take.add(new TakeQuestion(tq.getId(), number++, q.getQuestionContent(), tq.getPoints(),
                    choicesFor(test, attempt, tq.getId(), choices.getOrDefault(q.getId(), List.of())).stream()
                            .map(c -> new TakeChoice(c.getId(), c.getChoiceContent())).toList(),
                    a == null ? null : selected(a)));
        }
        return new AttemptSessionResponse(rawToken, test.getTestTitle(), attempt.getTakerName(), attempt.getAttemptStatus(),
                attempt.getDeadlineAt(), Instant.now(), inProgress ? take : List.of(), resumed);
    }

    /**
     * Result filtered by the test's visibility: score and number of correct answers unless hidden, per-question details
     * (with the correct choice and explanation) only when answers are visible.
     */
    AttemptResultResponse result(Test test, TestAttempt attempt) {
        if (attempt.getAttemptStatus() == TestAttempt.Status.IN_PROGRESS) {
            throw ApiException.badRequest("Bài làm chưa nộp");
        }
        List<TestQuestion> testQuestions = testQuestionRepository.findByTestIdOrderByDisplayOrderAscIdAsc(test.getId());
        BigDecimal max = testQuestions.stream().map(TestQuestion::getPoints).reduce(BigDecimal.ZERO, BigDecimal::add);
        Test.ResultVisibility visibility = test.getResultVisibility();
        boolean hidden = visibility == Test.ResultVisibility.HIDDEN;
        BigDecimal score = hidden ? null : attempt.getTotalScore();
        Map<Long, TestAttemptAnswer> answers = answerRepository.findByAttemptId(attempt.getId()).stream()
                .collect(Collectors.toMap(TestAttemptAnswer::getTestQuestionId, Function.identity()));
        Integer correctCount = hidden ? null : (int) answers.values().stream().filter(a -> Boolean.TRUE.equals(a.getCorrect())).count();
        List<ResultQuestion> details = List.of();
        boolean answersOpen = answersVisible(test, Instant.now())
                && (test.getResultVisibility() != Test.ResultVisibility.AFTER_CLOSE
                || !attemptRepository.existsByTestIdAndAttemptStatus(test.getId(), TestAttempt.Status.IN_PROGRESS));
        if (answersOpen) {
            Map<Long, Question> questions = questionRepository.findByIdIn(testQuestions.stream().map(TestQuestion::getQuestionId).toList())
                    .stream().collect(Collectors.toMap(Question::getId, Function.identity()));
            Map<Long, List<QuestionChoice>> choices = mapper.choices(questions.keySet());
            details = new ArrayList<>();
            int number = 1;
            for (TestQuestion tq : orderFor(test, attempt, testQuestions)) {
                Question q = questions.get(tq.getQuestionId());
                TestAttemptAnswer a = answers.get(tq.getId());
                details.add(new ResultQuestion(number++, q.getQuestionContent(), tq.getPoints(),
                        a != null ? a.getAwardedPoints() : BigDecimal.ZERO, a != null ? a.getCorrect() : Boolean.FALSE,
                        choicesFor(test, attempt, tq.getId(), choices.getOrDefault(q.getId(), List.of())).stream()
                                .map(c -> new ChoiceResponse(c.getId(), c.getChoiceContent(), c.isCorrect())).toList(),
                        a == null ? null : selected(a), q.getExplanation()));
            }
        }
        return new AttemptResultResponse(test.getTestTitle(), attempt.getTakerName(), attempt.getAttemptStatus(), visibility,
                score, hidden ? null : max, score == null ? null : GradingEngine.outOf10(score, max), correctCount,
                testQuestions.size(), attempt.getSubmittedAt(), details);
    }

    /** The single selected choice of an answer, or null when blank. */
    private static Long selected(TestAttemptAnswer answer) {
        return answer.getSelectedChoiceId();
    }

    /** Questions of the given tests in one query, grouped by test id (for max score and question count). */
    private Map<Long, List<TestQuestion>> questionsByTest(List<Long> testIds) {
        if (testIds.isEmpty()) {
            return Map.of();
        }
        return testQuestionRepository.findByTestIdIn(testIds).stream().collect(Collectors.groupingBy(TestQuestion::getTestId));
    }

    /** Active share link for the raw URL token; 404 otherwise. */
    private TestShareLink requireLink(String rawLinkToken) {
        return shareLinkRepository.findByTokenHashAndRevokedAtIsNull(SecureTokens.sha256Hex(rawLinkToken))
                .orElseThrow(() -> ApiException.notFound("bài kiểm tra"));
    }

    /** Loads a non-deleted test and rejects it when outside its open window. */
    private Test requireOpen(Long testId) {
        Test test = testRepository.findById(testId).filter(t -> t.getDeletedAt() == null)
                .orElseThrow(() -> ApiException.notFound("bài kiểm tra"));
        Instant now = Instant.now();
        if (!test.isOpenAt(now)) {
            throw ApiException.badRequest(test.getOpensAt() != null && test.getOpensAt().isAfter(now)
                    ? "Bài kiểm tra chưa mở" : "Bài kiểm tra đã đóng");
        }
        return test;
    }

    /** Attempt for the raw attempt token with a row lock held until the transaction ends; 404 otherwise. */
    private TestAttempt requireAttemptLocked(String rawAttemptToken) {
        return attemptRepository.findLockedByAttemptTokenHash(SecureTokens.sha256Hex(rawAttemptToken))
                .orElseThrow(() -> ApiException.notFound("bài làm"));
    }

    /** Attempt for the raw attempt token; 404 otherwise. */
    private TestAttempt requireAttempt(String rawAttemptToken) {
        return attemptRepository.findByAttemptTokenHash(SecureTokens.sha256Hex(rawAttemptToken))
                .orElseThrow(() -> ApiException.notFound("bài làm"));
    }

    /**
     * Rejects changes to submitted attempts, to tests that were closed, unpublished or deleted, after the test's close
     * time (plus a short grace period) and after the attempt's own deadline (same grace).
     */
    private void requireInProgress(TestAttempt attempt, Test test) {
        if (attempt.getAttemptStatus() != TestAttempt.Status.IN_PROGRESS) {
            throw new ApiException(HttpStatus.CONFLICT, "Bài đã nộp, không thể sửa đáp án");
        }
        Instant graceNow = Instant.now().minusSeconds(GRACE_SECONDS);
        if (test.getDeletedAt() != null || test.getTestStatus() != Test.Status.PUBLISHED
                || (test.getClosesAt() != null && !graceNow.isBefore(test.getClosesAt()))) {
            throw new ApiException(HttpStatus.CONFLICT, "Bài kiểm tra đã đóng");
        }
        if (isPastDeadline(attempt, graceNow)) {
            throw new ApiException(HttpStatus.CONFLICT, "Đã hết giờ làm bài");
        }
    }

    /** Whether the attempt has a deadline before the given time. */
    private static boolean isPastDeadline(TestAttempt attempt, Instant now) {
        return attempt.getDeadlineAt() != null && attempt.getDeadlineAt().isBefore(now);
    }

    /**
     * bcrypt check with throttling against guessing: 10 wrong codes per (link, client IP) and 500 per link in 15 minutes.
     * Once a limit is hit the code is not compared at all (429), so the response never reveals whether a guess was right.
     */
    private void checkPasscode(TestShareLink link, String passcode, String clientIp) {
        String clientKey = "pass:" + link.getId() + ":" + clientIp;
        String linkKey = "pass:" + link.getId();
        // Reserve a slot before comparing so parallel requests cannot all slip past the limit; a wrong code keeps it.
        if (!limiter.tryAcquire(clientKey, MAX_PASSCODE_FAILURES_PER_CLIENT, PASSCODE_WINDOW)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Nhập sai mã quá nhiều lần, vui lòng thử lại sau 15 phút");
        }
        if (!limiter.tryAcquire(linkKey, MAX_PASSCODE_FAILURES_PER_LINK, PASSCODE_WINDOW)) {
            limiter.release(clientKey);
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Nhập sai mã quá nhiều lần, vui lòng thử lại sau 15 phút");
        }
        if (!passwordEncoder.matches(passcode.trim(), link.getPasscodeHash())) {
            throw ApiException.badRequest("Mã làm bài không đúng");
        }
        limiter.release(clientKey);
        limiter.release(linkKey);
    }

    /** Classes the test is given to (the assignment list, or the single class of older tests). */
    static java.util.Set<Long> assignedClasses(Test test) {
        java.util.Set<Long> ids = new java.util.LinkedHashSet<>(test.getClassIds());
        if (test.getClassId() != null) {
            ids.add(test.getClassId());
        }
        return ids;
    }

    /**
     * Whether per-question answers may be shown by time/status: always for SCORE_AND_ANSWERS, and for AFTER_CLOSE once the
     * test is closed or its close time plus the save grace period has passed. For AFTER_CLOSE the caller must also check
     * that no attempt of the test is still in progress.
     */
    static boolean answersVisible(Test test, Instant now) {
        return switch (test.getResultVisibility()) {
            case SCORE_AND_ANSWERS -> true;
            case AFTER_CLOSE -> test.getTestStatus() == Test.Status.CLOSED
                    || (test.getClosesAt() != null && !test.getClosesAt().plusSeconds(GRACE_SECONDS).isAfter(now));
            default -> false;
        };
    }

    /**
     * Questions in the order this attempt sees them: shuffled with a seed from the attempt id when the test asks for it,
     * so reloading the page keeps the same order.
     */
    static List<TestQuestion> orderFor(Test test, TestAttempt attempt, List<TestQuestion> testQuestions) {
        if (!test.isShuffleQuestions() || testQuestions.size() < 2) {
            return testQuestions;
        }
        List<TestQuestion> shuffled = new ArrayList<>(testQuestions);
        java.util.Collections.shuffle(shuffled, new java.util.Random(attempt.getId() * 7919L));
        return shuffled;
    }

    /**
     * Choices in the order this attempt sees them: shuffled with a seed from the attempt and question when the test asks
     * for it, so the order is stable across reloads.
     */
    static <T> List<T> choicesFor(Test test, TestAttempt attempt, Long testQuestionId, List<T> choices) {
        if (!test.isShuffleChoices() || choices.size() < 2) {
            return choices;
        }
        List<T> shuffled = new ArrayList<>(choices);
        java.util.Collections.shuffle(shuffled, new java.util.Random(attempt.getId() * 31L + testQuestionId));
        return shuffled;
    }
}
