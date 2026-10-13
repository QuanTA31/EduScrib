package org.example.be.dto.assessment;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.example.be.entity.assessment.Test;
import org.example.be.entity.assessment.TestAttempt;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

/** Question bank (partitions + single-choice questions), tests, attempts (Module 3). */
public final class AssessmentDtos {

    /** Holder of nested DTO records; not instantiable. */
    private AssessmentDtos() {
    }

    // ----- partitions -----

    /** displayOrder null = keep (update) or last among siblings (create). */
    public record PartitionRequest(@NotBlank(message = "Nhập tên phân vùng") @Size(max = 150) String name,
                                   Long subjectId, Long parentId, Integer displayOrder) {
    }

    /**
     * One partition in depth-first order. {@code subjectName} is inherited from the nearest ancestor with a subject;
     * counts with "total" include sub-partitions.
     */
    public record PartitionResponse(Long id, String name, Long parentId, Long subjectId, String subjectName,
                                    int displayOrder, int depth, String path, long questionCount,
                                    long totalQuestionCount, long missingAnswerCount) {
    }

    /** The whole partition tree with counts, plus the virtual "not filed" node. */
    public record QuestionBankTreeResponse(List<PartitionResponse> partitions, long unassignedCount,
                                           long unassignedMissingAnswerCount, long totalQuestionCount,
                                           long totalMissingAnswerCount) {
    }

    // ----- questions -----

    public record ChoiceRequest(@NotBlank(message = "Nhập nội dung phương án") @Size(max = 2000) String content,
                                boolean correct) {
    }

    /** A single-choice question; no correct choice = answer key not set yet. difficultyLevel null = 2. */
    public record QuestionRequest(
            Long partitionId,
            @NotBlank(message = "Nhập nội dung câu hỏi") @Size(max = 10000) String content,
            @Min(1) @Max(5) Integer difficultyLevel,
            @Size(max = 5000) String explanation,
            @NotNull(message = "Nhập các phương án") @Valid List<ChoiceRequest> choices,
            @Size(max = 50) String gradeLevel,
            @Size(max = 200) String questionSource) {
    }

    /** Saves many questions at once (pasted text after preview) into one partition (null = not filed). */
    public record BulkCreateQuestionsRequest(Long partitionId,
                                             @NotEmpty(message = "Chưa có câu hỏi nào")
                                             @Size(max = 200, message = "Tối đa 200 câu mỗi lần") @Valid
                                             List<QuestionRequest> questions) {
    }

    public record ParseTextRequest(@NotBlank(message = "Dán nội dung câu hỏi") @Size(max = 200_000) String text) {
    }

    public record ParsedChoice(String content, boolean correct) {
    }

    /** A question recognised in pasted text, with what looked wrong (missing choices, unknown answer letter…). */
    public record ParsedQuestion(int number, String content, List<ParsedChoice> choices, String explanation,
                                 List<String> warnings) {
    }

    /** Plain text extracted from an uploaded Word file, to be reviewed and parsed by the teacher. */
    public record ExtractedTextResponse(String text) {
    }

    public record SetAnswerRequest(@NotNull(message = "Chọn đáp án đúng") Long choiceId) {
    }

    /** Moves questions to a partition; partitionId null = not filed. */
    public record BulkMoveRequest(@NotEmpty(message = "Chọn câu hỏi") Set<Long> questionIds, Long partitionId) {
    }

    /** How a bank question performed: tests using it and answers graded so far. */
    public record QuestionUsage(long testCount, long answeredCount, long correctCount, Integer correctPercent) {
    }

    public record ChoiceResponse(Long id, String content, boolean correct) {
    }

    public record QuestionResponse(Long id, String content, int difficultyLevel, Long partitionId, String partitionPath,
                                   String subjectName, String explanation, List<ChoiceResponse> choices,
                                   boolean hasAnswer, boolean usedInTests, String gradeLevel, String questionSource,
                                   QuestionUsage usage) {
    }

    /**
     * Attempts whose score changed after the answer key of a question was corrected; {@code exportedTests} are the
     * affected tests whose scores already sit in a gradebook column (the teacher exports again to update it).
     */
    public record RegradeResponse(int attempts, int changedAttempts, int tests, List<ExportedTestRef> exportedTests) {
    }

    /** A test referenced by id and title. */
    public record ExportedTestRef(Long testId, String title) {
    }

    // ----- random pick -----

    /** {@code questionCount} questions of a partition (with sub-partitions unless false), difficulty null = any. */
    public record RuleRequest(@NotNull(message = "Chọn phân vùng") Long partitionId, Boolean includeChildren,
                              @Min(1) @Max(5) Integer difficultyLevel,
                              @NotNull @Min(value = 1, message = "Số câu tối thiểu 1") @Max(200) Integer questionCount) {
    }

    public record RandomPickRequest(@NotEmpty(message = "Thêm ít nhất một dòng lấy ngẫu nhiên") @Valid List<RuleRequest> rules,
                                    Set<Long> excludeQuestionIds) {
    }

    public record RuleResponse(Long id, Long partitionId, String partitionPath, Integer difficultyLevel,
                               boolean includeChildren, int questionCount, long availableQuestions) {
    }

    /** Picked questions in rule order and, per rule, how many could be picked. */
    public record RandomPickResponse(List<QuestionResponse> questions, List<RuleResponse> rules, List<String> shortages) {
    }

    // ----- tests -----

    /** points null = 10 points shared equally by all questions. */
    public record TestQuestionItem(@NotNull Long questionId,
                                   @DecimalMin(value = "0.01", message = "Điểm mỗi câu tối thiểu 0,01")
                                   @DecimalMax("100") BigDecimal points) {
    }

    /** Replaces the whole question list (order = list order) and optionally the saved random rules. */
    public record SaveTestQuestionsRequest(@NotNull @Size(max = 200, message = "Tối đa 200 câu mỗi bài") @Valid
                                           List<TestQuestionItem> items,
                                           @Valid List<RuleRequest> rules) {
    }

    public record TestRequest(
            @NotBlank(message = "Nhập tên bài kiểm tra") @Size(max = 200) String title,
            @Size(max = 5000) String description,
            Long classId,
            @Min(value = 1, message = "Thời gian làm bài tối thiểu 1 phút") @Max(600) Integer durationMinutes,
            Instant opensAt,
            Instant closesAt,
            boolean requiresLogin,
            @Min(1) @Max(20) int maxAttemptsPerTaker,
            @NotNull Test.ResultVisibility resultVisibility,
            /** All classes the test is given to; when empty, {@code classId} alone is used. */
            List<Long> classIds,
            /** Null (not sent) means false. */
            Boolean shuffleQuestions,
            Boolean shuffleChoices,
            /** HIGHEST (default) or LATEST attempt counts for the gradebook. */
            Test.ScorePolicy scorePolicy,
            /** When not null, replaces the question list (test creation wizard). */
            @Size(max = 200, message = "Tối đa 200 câu mỗi bài") @Valid List<TestQuestionItem> questions,
            /** When not null, replaces the saved random rules. */
            @Valid List<RuleRequest> rules,
            /** true = publish right after saving. */
            Boolean publish) {

        /** Single-class request without shuffling or questions (kept for existing callers). */
        public TestRequest(String title, String description, Long classId, Integer durationMinutes, Instant opensAt,
                           Instant closesAt, boolean requiresLogin, int maxAttemptsPerTaker,
                           Test.ResultVisibility resultVisibility) {
            this(title, description, classId, durationMinutes, opensAt, closesAt, requiresLogin, maxAttemptsPerTaker,
                    resultVisibility, null, false, false, null, null, null, null);
        }

        /** Settings without questions (kept for existing callers). */
        public TestRequest(String title, String description, Long classId, Integer durationMinutes, Instant opensAt,
                           Instant closesAt, boolean requiresLogin, int maxAttemptsPerTaker,
                           Test.ResultVisibility resultVisibility, List<Long> classIds, Boolean shuffleQuestions,
                           Boolean shuffleChoices, Test.ScorePolicy scorePolicy) {
            this(title, description, classId, durationMinutes, opensAt, closesAt, requiresLogin, maxAttemptsPerTaker,
                    resultVisibility, classIds, shuffleQuestions, shuffleChoices, scorePolicy, null, null, null);
        }
    }

    public record TestSummaryResponse(Long id, String title, Long classId, String className, Test.Status status,
                                      Integer durationMinutes, Instant opensAt, Instant closesAt, boolean requiresLogin,
                                      int questionCount, BigDecimal maxScore, long attemptCount, int missingAnswerCount,
                                      boolean openNow, Instant createdAt, List<Long> classIds, List<String> classNames,
                                      long assignedStudentCount, long submittedStudentCount) {
    }

    /** Numbers on top of the test list. */
    public record TestsOverviewResponse(long totalTests, long openTests, long closedTests, long draftTests,
                                        long attemptsThisMonth, long attemptsLastMonth, BigDecimal averageOutOf10,
                                        long questionBankSize, long missingAnswerQuestions) {
    }

    public record TestQuestionResponse(Long testQuestionId, int displayOrder, BigDecimal points, QuestionResponse question) {
    }

    public record ShareLinkResponse(Long id, Instant createdAt) {
    }

    /** {@code editable} = no attempt yet, so the question list can still change. */
    public record TestDetailResponse(TestSummaryResponse summary, String description, int maxAttemptsPerTaker,
                                     Test.ResultVisibility resultVisibility, List<TestQuestionResponse> questions,
                                     List<RuleResponse> rules, List<ShareLinkResponse> shareLinks,
                                     boolean shuffleQuestions, boolean shuffleChoices, Test.ScorePolicy scorePolicy,
                                     boolean editable) {
    }

    /** passcode empty = generated (6 digits). */
    public record CreateShareLinkRequest(@Pattern(regexp = "^$|^[A-Za-z0-9]{4,12}$", message = "Mã 4–12 ký tự chữ hoặc số") String passcode) {
    }

    /** Shown once: the raw link token and passcode are never stored. */
    public record CreatedShareLinkResponse(Long id, String url, String passcode) {
    }

    // ----- taking a test -----

    public record TestEntryResponse(String title, String description, String teacherName, Integer durationMinutes,
                                    Instant opensAt, Instant closesAt, long questionCount, boolean openNow,
                                    boolean requiresLogin, Instant serverNow) {
    }

    public record StartByLinkRequest(@NotBlank(message = "Nhập mã làm bài") @Size(max = 12) String passcode,
                                     @NotBlank(message = "Nhập họ tên") @Size(max = 100) String takerName) {
    }

    public record TakeChoice(Long id, String content) {
    }

    public record TakeQuestion(Long testQuestionId, int number, String content, BigDecimal points,
                               List<TakeChoice> choices, Long selectedChoiceId) {
    }

    /** attemptToken is returned only when the attempt starts (kept by the browser for autosave/submit). */
    public record AttemptSessionResponse(String attemptToken, String testTitle, String takerName, TestAttempt.Status status,
                                         Instant deadlineAt, Instant serverNow, List<TakeQuestion> questions,
                                         boolean resumed) {
    }

    /** choiceId null = clear the answer. */
    public record SaveAnswerRequest(@NotNull Long testQuestionId, Long choiceId) {
    }

    public record ResultQuestion(int number, String content, BigDecimal points, BigDecimal awardedPoints, Boolean correct,
                                 List<ChoiceResponse> choices, Long selectedChoiceId, String explanation) {
    }

    /** score is null while hidden; questions only when answers are visible. */
    public record AttemptResultResponse(String testTitle, String takerName, TestAttempt.Status status,
                                        Test.ResultVisibility visibility, BigDecimal score, BigDecimal maxScore,
                                        BigDecimal scoreOutOf10, Integer correctCount, int questionCount,
                                        Instant submittedAt, List<ResultQuestion> questions) {
    }

    // ----- teacher: attempts -----

    public record AttemptSummaryResponse(Long id, String takerName, Long studentId, String studentName, boolean anonymous,
                                         TestAttempt.Status status, Instant startedAt, Instant submittedAt,
                                         BigDecimal totalScore, BigDecimal maxScore, BigDecimal scoreOutOf10,
                                         int correctCount, int questionCount, Long durationSeconds, boolean autoMatched) {
    }

    public record AttemptAnswerResponse(Long testQuestionId, int number, QuestionResponse question, BigDecimal points,
                                        Long selectedChoiceId, Boolean correct, BigDecimal awardedPoints) {
    }

    public record AttemptDetailResponse(AttemptSummaryResponse summary, Long testId, String testTitle, Long classId,
                                        List<AttemptAnswerResponse> answers) {
    }

    public record MatchAttemptRequest(Long studentId) {
    }

    public record ExportToGradebookRequest(@NotNull Long componentId, @Size(max = 100) String itemName, LocalDate assessedOn) {
    }

    public record ExportToGradebookResponse(Long gradeItemId, int exportedScores, int skippedTakers, boolean updatedExisting) {
    }

    /** A gradebook column of one class that holds the exported scores of a test; exportedAt may be null. */
    public record GradebookExportResponse(Long classId, String className, Long componentId, String componentName,
                                          Long gradeItemId, String itemName, Instant exportedAt) {
    }

    /** Result of auto-matching anonymous attempts: newly matched and still unmatched submitted attempts. */
    public record AutoMatchResponse(int matched, int unmatched) {
    }

    /** How many takers picked one choice (label A, B, C…). */
    public record ChoiceStat(Long choiceId, String label, String content, boolean correct, long count) {
    }

    public record QuestionStat(int number, Long questionId, String content, BigDecimal points, long answered,
                               long correct, BigDecimal averagePoints, List<ChoiceStat> choices) {
    }

    public record TestStatsResponse(long attempts, long graded, BigDecimal averageOutOf10, BigDecimal highestOutOf10,
                                    BigDecimal lowestOutOf10, List<QuestionStat> questions,
                                    /** 10 buckets of graded scores out of 10: [0,1), [1,2) ... [9,10]. */
                                    List<Long> scoreDistribution, long assignedStudents, long submittedStudents,
                                    Integer completionPercent) {
    }

    // ----- student portal -----

    public record StudentTestResponse(Long testId, String title, String className, String teacherName,
                                      Integer durationMinutes, Instant opensAt, Instant closesAt, boolean openNow,
                                      int attemptsUsed, int maxAttempts, Long lastAttemptId, TestAttempt.Status lastStatus,
                                      BigDecimal lastScoreOutOf10, boolean canStart, Test.ScorePolicy scorePolicy,
                                      int questionCount, boolean resumable) {
    }

    /** Rule-based strength per partition from graded test answers (Module 4 light). */
    public record TopicMastery(Long topicId, String topicName, long answered, long correct, int percent, String level) {
    }
}
