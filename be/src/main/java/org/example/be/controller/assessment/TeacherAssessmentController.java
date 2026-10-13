package org.example.be.controller.assessment;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.be.dto.assessment.AssessmentDtos.AttemptDetailResponse;
import org.example.be.dto.assessment.AssessmentDtos.AttemptSummaryResponse;
import org.example.be.dto.assessment.AssessmentDtos.BulkCreateQuestionsRequest;
import org.example.be.dto.assessment.AssessmentDtos.BulkMoveRequest;
import org.example.be.dto.assessment.AssessmentDtos.CreateShareLinkRequest;
import org.example.be.dto.assessment.AssessmentDtos.CreatedShareLinkResponse;
import org.example.be.dto.assessment.AssessmentDtos.ExportToGradebookRequest;
import org.example.be.dto.assessment.AssessmentDtos.ExtractedTextResponse;
import org.example.be.dto.assessment.AssessmentDtos.AutoMatchResponse;
import org.example.be.dto.assessment.AssessmentDtos.ExportToGradebookResponse;
import org.example.be.dto.assessment.AssessmentDtos.GradebookExportResponse;
import org.example.be.dto.assessment.AssessmentDtos.MatchAttemptRequest;
import org.example.be.dto.assessment.AssessmentDtos.ParseTextRequest;
import org.example.be.dto.assessment.AssessmentDtos.ParsedQuestion;
import org.example.be.dto.assessment.AssessmentDtos.PartitionRequest;
import org.example.be.dto.assessment.AssessmentDtos.PartitionResponse;
import org.example.be.dto.assessment.AssessmentDtos.QuestionBankTreeResponse;
import org.example.be.dto.assessment.AssessmentDtos.QuestionRequest;
import org.example.be.dto.assessment.AssessmentDtos.QuestionResponse;
import org.example.be.dto.assessment.AssessmentDtos.RandomPickRequest;
import org.example.be.dto.assessment.AssessmentDtos.RandomPickResponse;
import org.example.be.dto.assessment.AssessmentDtos.RegradeResponse;
import org.example.be.dto.assessment.AssessmentDtos.SaveTestQuestionsRequest;
import org.example.be.dto.assessment.AssessmentDtos.SetAnswerRequest;
import org.example.be.dto.assessment.AssessmentDtos.TestDetailResponse;
import org.example.be.dto.assessment.AssessmentDtos.TestRequest;
import org.example.be.dto.assessment.AssessmentDtos.TestStatsResponse;
import org.example.be.dto.assessment.AssessmentDtos.TestSummaryResponse;
import org.example.be.dto.assessment.AssessmentDtos.TestsOverviewResponse;
import org.example.be.entity.assessment.Test;
import org.example.be.service.assessment.QuestionBankService;
import org.example.be.service.assessment.QuestionBankService.QuestionFilter;
import org.example.be.service.assessment.QuestionBankService.SubjectOption;
import org.example.be.service.assessment.QuestionPartitionService;
import org.example.be.service.assessment.TestService;
import org.example.be.auth.security.AuthenticatedUser;
import org.example.be.util.Downloads;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@RestController
@RequestMapping("/api/v1/teacher")
@RequiredArgsConstructor
public class TeacherAssessmentController {

    private final QuestionBankService bankService;
    private final QuestionPartitionService partitionService;
    private final TestService testService;

    /** GET /api/v1/teacher/subject-options — teacher only; the teacher's subjects (id + name) for partition forms. */
    @GetMapping("/subject-options")
    public List<SubjectOption> subjects() {
        return bankService.subjects(teacherId());
    }

    // ----- partitions -----

    /**
     * GET /api/v1/teacher/question-partitions — teacher only; the bank's partition tree (depth-first) with question and
     * missing-answer counts, plus the "not filed" bucket.
     */
    @GetMapping("/question-partitions")
    public QuestionBankTreeResponse partitions() {
        return partitionService.list(teacherId());
    }

    /** POST /api/v1/teacher/question-partitions — teacher only; creates a partition (root or under a parent). */
    @PostMapping("/question-partitions")
    public PartitionResponse createPartition(@Valid @RequestBody PartitionRequest request) {
        return partitionService.save(teacherId(), null, request);
    }

    /**
     * PUT /api/v1/teacher/question-partitions/{partitionId} — teacher only; renames, changes subject, moves or reorders
     * a partition; 404 for another teacher's partition.
     */
    @PutMapping("/question-partitions/{partitionId}")
    public PartitionResponse updatePartition(@PathVariable Long partitionId, @Valid @RequestBody PartitionRequest request) {
        return partitionService.save(teacherId(), partitionId, request);
    }

    /**
     * DELETE /api/v1/teacher/question-partitions/{partitionId}?moveQuestionsTo= — teacher only; deletes a partition
     * without sub-partitions, moving its questions to another partition (or "not filed" when absent).
     */
    @DeleteMapping("/question-partitions/{partitionId}")
    public void deletePartition(@PathVariable Long partitionId, @RequestParam(required = false) Long moveQuestionsTo) {
        partitionService.delete(teacherId(), partitionId, moveQuestionsTo);
    }

    // ----- questions -----

    /**
     * GET /api/v1/teacher/questions — teacher only; bank questions of a partition (with sub-partitions by default), the
     * "not filed" ones ({@code unassigned=true}) or all, filtered by missing answer, difficulty, keyword, grade level
     * and source, with usage statistics.
     */
    @GetMapping("/questions")
    public List<QuestionResponse> questions(@RequestParam(required = false) Long partitionId,
                                            @RequestParam(defaultValue = "true") boolean includeChildren,
                                            @RequestParam(defaultValue = "false") boolean unassigned,
                                            @RequestParam(defaultValue = "false") boolean missingAnswer,
                                            @RequestParam(required = false) Short difficulty,
                                            @RequestParam(required = false) String q,
                                            @RequestParam(required = false) String gradeLevel,
                                            @RequestParam(required = false) String source) {
        return bankService.questions(teacherId(), new QuestionFilter(partitionId, includeChildren, unassigned, missingAnswer,
                difficulty, q, gradeLevel, source));
    }

    /** GET /api/v1/teacher/questions/{questionId} — teacher only; one question with its choices and answer key. */
    @GetMapping("/questions/{questionId}")
    public QuestionResponse question(@PathVariable Long questionId) {
        return bankService.question(teacherId(), questionId);
    }

    /** POST /api/v1/teacher/questions — teacher only; adds a single-choice question (answer key optional). */
    @PostMapping("/questions")
    public QuestionResponse createQuestion(@Valid @RequestBody QuestionRequest request) {
        return bankService.create(teacherId(), request);
    }

    /** POST /api/v1/teacher/questions/bulk — teacher only; saves many questions into one partition (all or nothing). */
    @PostMapping("/questions/bulk")
    public List<QuestionResponse> bulkCreate(@Valid @RequestBody BulkCreateQuestionsRequest request) {
        return bankService.bulkCreate(teacherId(), request);
    }

    /** POST /api/v1/teacher/questions/parse-text — teacher only; splits pasted text into questions (preview, not saved). */
    @PostMapping("/questions/parse-text")
    public List<ParsedQuestion> parseText(@Valid @RequestBody ParseTextRequest request) {
        return bankService.parseText(request.text());
    }

    /**
     * POST /api/v1/teacher/questions/extract-text — teacher only; returns the text of an uploaded .docx (paragraphs,
     * table cells, list numbers) for the paste-import box; the file is not stored.
     */
    @PostMapping(value = "/questions/extract-text", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ExtractedTextResponse extractText(@RequestPart("file") MultipartFile file) throws IOException {
        bankService.checkDocxUpload(file.getOriginalFilename(), file.getSize());
        return bankService.extractText(file.getOriginalFilename(), file.getBytes());
    }

    /** POST /api/v1/teacher/questions/bulk-move — teacher only; moves questions to a partition (null = not filed). */
    @PostMapping("/questions/bulk-move")
    public List<QuestionResponse> bulkMove(@Valid @RequestBody BulkMoveRequest request) {
        return bankService.bulkMove(teacherId(), request);
    }

    /**
     * PUT /api/v1/teacher/questions/{questionId} — teacher only; edits a question (number of choices is locked and the
     * answer key required once used in a test).
     */
    @PutMapping("/questions/{questionId}")
    public QuestionResponse updateQuestion(@PathVariable Long questionId, @Valid @RequestBody QuestionRequest request) {
        return bankService.update(teacherId(), questionId, request);
    }

    /** PUT /api/v1/teacher/questions/{questionId}/answer — teacher only; sets the correct choice (quick answer key). */
    @PutMapping("/questions/{questionId}/answer")
    public QuestionResponse setAnswer(@PathVariable Long questionId, @Valid @RequestBody SetAnswerRequest request) {
        return bankService.setAnswer(teacherId(), questionId, request.choiceId());
    }

    /** POST /api/v1/teacher/questions/{questionId}/duplicate — teacher only; copies a question in the same partition. */
    @PostMapping("/questions/{questionId}/duplicate")
    public QuestionResponse duplicateQuestion(@PathVariable Long questionId) {
        return bankService.duplicate(teacherId(), questionId);
    }

    /**
     * POST /api/v1/teacher/questions/{questionId}/regrade — teacher only; re-grades submitted answers to this question in
     * all of the teacher's tests after its answer key changed.
     */
    @PostMapping("/questions/{questionId}/regrade")
    public RegradeResponse regrade(@PathVariable Long questionId) {
        return testService.regradeQuestion(teacherId(), questionId);
    }

    /** DELETE /api/v1/teacher/questions/{questionId} — teacher only; removes a question from the bank. */
    @DeleteMapping("/questions/{questionId}")
    public void deleteQuestion(@PathVariable Long questionId) {
        bankService.delete(teacherId(), questionId);
    }

    /**
     * POST /api/v1/teacher/questions/random-pick — teacher only; picks random questions with an answer key per rule
     * (partition × difficulty × count) without saving anything.
     */
    @PostMapping("/questions/random-pick")
    public RandomPickResponse randomPick(@Valid @RequestBody RandomPickRequest request) {
        return bankService.randomPick(teacherId(), request);
    }

    // ----- tests -----

    /** GET /api/v1/teacher/tests — teacher only; the teacher's tests with question count, points and attempt counts. */
    @GetMapping("/tests")
    public List<TestSummaryResponse> tests() {
        return testService.tests(teacherId());
    }

    /** GET /api/v1/teacher/tests/overview — teacher only; counts by state, monthly attempts, average score, bank size. */
    @GetMapping("/tests/overview")
    public TestsOverviewResponse testsOverview() {
        return testService.overview(teacherId());
    }

    /** GET /api/v1/teacher/tests/{testId}/attempts/export — teacher only; all attempts of the test as Excel. */
    @GetMapping("/tests/{testId}/attempts/export")
    public ResponseEntity<byte[]> exportAttempts(@PathVariable Long testId) {
        return Downloads.attachment(testService.exportAttempts(teacherId(), testId), Downloads.XLSX, "bai-lam.xlsx");
    }

    /** POST /api/v1/teacher/tests — teacher only; creates a test, optionally with its questions, and may publish it. */
    @PostMapping("/tests")
    public TestDetailResponse createTest(@Valid @RequestBody TestRequest request) {
        return testService.saveTest(teacherId(), null, request);
    }

    /**
     * GET /api/v1/teacher/tests/{testId} — teacher only; test settings, questions, generation rules and share links.
     */
    @GetMapping("/tests/{testId}")
    public TestDetailResponse test(@PathVariable Long testId) {
        return testService.test(teacherId(), testId);
    }

    /** PUT /api/v1/teacher/tests/{testId} — teacher only; updates test settings. */
    @PutMapping("/tests/{testId}")
    public TestDetailResponse updateTest(@PathVariable Long testId, @Valid @RequestBody TestRequest request) {
        return testService.saveTest(teacherId(), testId, request);
    }

    /** DELETE /api/v1/teacher/tests/{testId} — teacher only; deletes a test and revokes its links. */
    @DeleteMapping("/tests/{testId}")
    public void deleteTest(@PathVariable Long testId) {
        testService.deleteTest(teacherId(), testId);
    }

    /**
     * POST /api/v1/teacher/tests/{testId}/duplicate — teacher only; copies a test with its questions as a new draft.
     */
    @PostMapping("/tests/{testId}/duplicate")
    public TestDetailResponse duplicate(@PathVariable Long testId) {
        return testService.duplicate(teacherId(), testId);
    }

    /** POST /api/v1/teacher/tests/{testId}/status — teacher only; publishes, closes or returns a test to draft. */
    @PostMapping("/tests/{testId}/status")
    public TestDetailResponse setStatus(@PathVariable Long testId, @RequestParam Test.Status status) {
        return testService.setStatus(teacherId(), testId, status);
    }

    /**
     * PUT /api/v1/teacher/tests/{testId}/questions — teacher only; replaces the question list (order and points; points
     * omitted = 10 shared equally) and optionally the saved random rules, while nobody has started the test.
     */
    @PutMapping("/tests/{testId}/questions")
    public TestDetailResponse saveQuestions(@PathVariable Long testId, @Valid @RequestBody SaveTestQuestionsRequest request) {
        return testService.replaceQuestions(teacherId(), testId, request);
    }

    /**
     * POST /api/v1/teacher/tests/{testId}/share-links — teacher only; creates a public link with a passcode (shown
     * once).
     */
    @PostMapping("/tests/{testId}/share-links")
    public CreatedShareLinkResponse createShareLink(@PathVariable Long testId, @Valid @RequestBody CreateShareLinkRequest request) {
        return testService.createShareLink(teacherId(), testId, request);
    }

    /** DELETE /api/v1/teacher/test-share-links/{linkId} — teacher only; revokes a public link. */
    @DeleteMapping("/test-share-links/{linkId}")
    public void revokeShareLink(@PathVariable Long linkId) {
        testService.revokeShareLink(teacherId(), linkId);
    }

    /** GET /api/v1/teacher/tests/{testId}/attempts — teacher only; all attempts of the test. */
    @GetMapping("/tests/{testId}/attempts")
    public List<AttemptSummaryResponse> attempts(@PathVariable Long testId) {
        return testService.attempts(teacherId(), testId);
    }

    /** GET /api/v1/teacher/tests/{testId}/stats — teacher only; score summary and per-question statistics. */
    @GetMapping("/tests/{testId}/stats")
    public TestStatsResponse stats(@PathVariable Long testId) {
        return testService.stats(teacherId(), testId);
    }

    /**
     * POST /api/v1/teacher/tests/{testId}/export-to-gradebook — teacher only; writes best scores (out of 10) into a
     * gradebook column.
     */
    @PostMapping("/tests/{testId}/export-to-gradebook")
    public ExportToGradebookResponse exportToGradebook(@PathVariable Long testId,
                                                       @Valid @RequestBody ExportToGradebookRequest request) {
        return testService.exportToGradebook(teacherId(), testId, request);
    }

    /** GET /api/v1/teacher/tests/{testId}/gradebook-exports — teacher only; columns holding this test's scores; 404 if not owned. */
    @GetMapping("/tests/{testId}/gradebook-exports")
    public List<GradebookExportResponse> gradebookExports(@PathVariable Long testId) {
        return testService.gradebookExports(teacherId(), testId);
    }

    /**
     * POST /api/v1/teacher/tests/{testId}/attempts/auto-match — teacher only; links unlinked anonymous attempts by
     * name; 404 if the test belongs to another teacher.
     */
    @PostMapping("/tests/{testId}/attempts/auto-match")
    public AutoMatchResponse autoMatch(@PathVariable Long testId) {
        return testService.autoMatchAttempts(teacherId(), testId);
    }

    /** GET /api/v1/teacher/test-attempts/{attemptId} — teacher only; answers of one attempt for review. */
    @GetMapping("/test-attempts/{attemptId}")
    public AttemptDetailResponse attempt(@PathVariable Long attemptId) {
        return testService.attempt(teacherId(), attemptId);
    }

    /**
     * POST /api/v1/teacher/test-attempts/{attemptId}/match — teacher only; links an anonymous link attempt to a student
     * (null unlinks).
     */
    @PostMapping("/test-attempts/{attemptId}/match")
    public AttemptSummaryResponse match(@PathVariable Long attemptId, @RequestBody MatchAttemptRequest request) {
        return testService.match(teacherId(), attemptId, request.studentId());
    }

    /** Id of the signed-in teacher. */
    private static Long teacherId() {
        return AuthenticatedUser.currentUserId();
    }
}
