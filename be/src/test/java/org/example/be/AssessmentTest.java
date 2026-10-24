package org.example.be;

import org.example.be.dto.assessment.AssessmentDtos.AttemptResultResponse;
import org.example.be.dto.assessment.AssessmentDtos.AttemptSessionResponse;
import org.example.be.dto.assessment.AssessmentDtos.BulkCreateQuestionsRequest;
import org.example.be.dto.assessment.AssessmentDtos.ChoiceRequest;
import org.example.be.dto.assessment.AssessmentDtos.CreateShareLinkRequest;
import org.example.be.dto.assessment.AssessmentDtos.CreatedShareLinkResponse;
import org.example.be.dto.assessment.AssessmentDtos.ExportToGradebookRequest;
import org.example.be.dto.assessment.AssessmentDtos.ParsedQuestion;
import org.example.be.dto.assessment.AssessmentDtos.PartitionRequest;
import org.example.be.dto.assessment.AssessmentDtos.QuestionBankTreeResponse;
import org.example.be.dto.assessment.AssessmentDtos.QuestionRequest;
import org.example.be.dto.assessment.AssessmentDtos.QuestionResponse;
import org.example.be.dto.assessment.AssessmentDtos.RandomPickRequest;
import org.example.be.dto.assessment.AssessmentDtos.RandomPickResponse;
import org.example.be.dto.assessment.AssessmentDtos.RegradeResponse;
import org.example.be.dto.assessment.AssessmentDtos.RuleRequest;
import org.example.be.dto.assessment.AssessmentDtos.SaveAnswerRequest;
import org.example.be.dto.assessment.AssessmentDtos.SaveTestQuestionsRequest;
import org.example.be.dto.assessment.AssessmentDtos.StartByLinkRequest;
import org.example.be.dto.assessment.AssessmentDtos.TakeQuestion;
import org.example.be.dto.assessment.AssessmentDtos.TestDetailResponse;
import org.example.be.dto.assessment.AssessmentDtos.TestEntryResponse;
import org.example.be.dto.assessment.AssessmentDtos.TestQuestionItem;
import org.example.be.dto.assessment.AssessmentDtos.TestQuestionResponse;
import org.example.be.dto.assessment.AssessmentDtos.StudentTestResponse;
import org.example.be.dto.assessment.AssessmentDtos.TestRequest;
import org.example.be.entity.assessment.Test;
import org.example.be.entity.assessment.TestAttempt;
import org.example.be.service.assessment.QuestionBankService;
import org.example.be.service.assessment.QuestionBankService.QuestionFilter;
import org.example.be.service.assessment.QuestionPartitionService;
import org.example.be.service.assessment.QuestionTextParser;
import org.example.be.service.assessment.TestService;
import org.example.be.service.assessment.TestTakingService;
import org.example.be.auth.entity.UserRole;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.exception.ApiException;
import org.example.be.entity.finance.FeeModel;
import org.example.be.dto.grading.GradingDtos.ComponentRequest;
import org.example.be.dto.grading.GradingDtos.ComponentResponse;
import org.example.be.service.grading.GradebookService;
import org.example.be.support.IntegrationTest;
import org.example.be.util.SlidingWindowLimiter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import jakarta.persistence.EntityManager;
import org.springframework.mock.web.MockMultipartFile;
import org.apache.poi.xwpf.usermodel.XWPFAbstractNum;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFNumbering;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.example.be.service.assessment.DocxTextExtractor;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTAbstractNum;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTLvl;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.STNumberFormat;
import org.apache.poi.xwpf.usermodel.XWPFTable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Module 3: partitioned question bank, single-choice questions with an answer key, tests built from the bank, link +
 * passcode, automatic grading, regrading, gradebook export and tenant isolation.
 */
class AssessmentTest extends IntegrationTest {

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
    private JdbcClient jdbc;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private SlidingWindowLimiter limiter;

    /** Clears the in-memory passcode counters so every case starts with a fresh limit. */
    @org.junit.jupiter.api.BeforeEach
    void clearPasscodeLimiter() {
        limiter.clear();
    }

    /** Anonymous link taker is graded on submit (exact choice only), then the score goes to the gradebook. */
    @org.junit.jupiter.api.Test
    void anonymousTakerIsAutoGradedOnSubmitThenExportedToGradebook() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = createClass(teacher, "Toán 7", FeeModel.MONTHLY, 500_000, LocalDate.now());
        Long studentId = createManagedStudent(teacher, "An", classroom.id());
        QuestionResponse q1 = question(teacher, null, "2 + 2 = ?", "4", "3", "5");
        QuestionResponse q2 = question(teacher, null, "3 × 3 = ?", "9", "6", "12");
        QuestionResponse q3 = question(teacher, null, "10 : 2 = ?", "5", "2", "8");

        TestDetailResponse test = testService.saveTest(teacher, null, testRequest("Kiểm tra 15 phút", classroom.id(), false,
                Test.ResultVisibility.SCORE_AND_ANSWERS, List.of(new TestQuestionItem(q1.id(), new BigDecimal("2")),
                        new TestQuestionItem(q2.id(), new BigDecimal("3")), new TestQuestionItem(q3.id(), new BigDecimal("5"))), true));
        assertThat(test.summary().status()).isEqualTo(Test.Status.PUBLISHED);
        assertThat(test.summary().maxScore()).isEqualByComparingTo("10");
        CreatedShareLinkResponse link = testService.createShareLink(teacher, test.summary().id(), new CreateShareLinkRequest("ABC123"));
        String linkToken = link.url().substring(link.url().lastIndexOf('/') + 1);

        assertThatThrownBy(() -> takingService.startByLink(linkToken, new StartByLinkRequest("WRONG1", "An")))
                .isInstanceOf(ApiException.class);
        AttemptSessionResponse session = takingService.startByLink(linkToken, new StartByLinkRequest("ABC123", "Nguyễn An"));
        List<TakeQuestion> q = session.questions();
        assertThat(q).hasSize(3);
        answer(session, q.get(0), "4");
        answer(session, q.get(1), "6");   // wrong
        answer(session, q.get(2), "8");
        answer(session, q.get(2), "5");   // changed mind: the last choice counts
        assertThatThrownBy(() -> takingService.saveAnswer(session.attemptToken(),
                new SaveAnswerRequest(q.get(0).testQuestionId(), q.get(1).choices().getFirst().id())))
                .isInstanceOf(ApiException.class); // choice of another question

        AttemptResultResponse result = takingService.submit(session.attemptToken());
        assertThat(result.status()).isEqualTo(TestAttempt.Status.GRADED);
        assertThat(result.score()).isEqualByComparingTo("7");
        assertThat(result.correctCount()).isEqualTo(2);
        assertThat(result.questions()).hasSize(3);
        assertThat(result.questions().get(1).choices()).anyMatch(c -> c.correct() && c.content().equals("9"));
        assertThatThrownBy(() -> takingService.startByLink(linkToken, new StartByLinkRequest("ABC123", "nguyễn an")))
                .isInstanceOf(ApiException.class); // one attempt per name

        Long attemptId = testService.attempts(teacher, test.summary().id()).getFirst().id();
        assertThat(testService.attempts(teacher, test.summary().id()).getFirst().correctCount()).isEqualTo(2);
        testService.match(teacher, attemptId, studentId);
        var stats = testService.stats(teacher, test.summary().id());
        assertThat(stats.questions().get(1).choices()).extracting("label").containsExactly("A", "B", "C");
        assertThat(stats.questions().get(1).choices().stream().mapToLong(c -> c.count()).sum()).isEqualTo(1);

        ComponentResponse component = gradebookService.createComponent(teacher, classroom.id(),
                new ComponentRequest("Kiểm tra", new BigDecimal("100"), null, 0));
        var export = testService.exportToGradebook(teacher, test.summary().id(), new ExportToGradebookRequest(component.id(), null, null));
        assertThat(export.exportedScores()).isEqualTo(1);
        assertThat(gradebookService.gradebook(teacher, classroom.id()).rows().getFirst().finalScore()).isEqualByComparingTo("7");
    }

    /**
     * Partitions nest (max 5 levels, no cycles), questions are searched per partition, a test cannot be published while
     * a question misses its answer key, and correcting the key regrades past attempts.
     */
    @org.junit.jupiter.api.Test
    void partitionsAnswerKeyPublishingAndRegrading() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = createClass(teacher, "Toán 6", FeeModel.MONTHLY, 1, LocalDate.now());
        Long[] member = createStudentAccount("Học viên");
        enrollAccount(teacher, member[1], classroom.id());

        Long root = partitionService.save(teacher, null, new PartitionRequest("Toán 6", null, null, null)).id();
        Long chapter = partitionService.save(teacher, null, new PartitionRequest("Phân số", null, root, null)).id();
        assertThatThrownBy(() -> partitionService.save(teacher, null, new PartitionRequest("phân số", null, root, null)))
                .isInstanceOf(ApiException.class); // same name at the same level
        assertThatThrownBy(() -> partitionService.save(teacher, root, new PartitionRequest("Toán 6", null, chapter, null)))
                .isInstanceOf(ApiException.class); // cycle
        Long parent = chapter;
        for (int level = 3; level <= 5; level++) {
            parent = partitionService.save(teacher, null, new PartitionRequest("Cấp " + level, null, parent, null)).id();
        }
        Long deepest = parent;
        assertThatThrownBy(() -> partitionService.save(teacher, null, new PartitionRequest("Cấp 6", null, deepest, null)))
                .isInstanceOf(ApiException.class);

        QuestionResponse withKey = question(teacher, root, "1/2 + 1/2 = ?", "1", "2", "1/4");
        QuestionResponse noKey = bankService.create(teacher, new QuestionRequest(chapter, "Phân số nào bằng 2/4?", 2, null,
                List.of(new ChoiceRequest("1/3", false), new ChoiceRequest("1/2", false), new ChoiceRequest("2/3", false)), null, null));
        assertThat(noKey.hasAnswer()).isFalse();
        assertThat(noKey.partitionPath()).isEqualTo("Toán 6 › Phân số");
        assertThatThrownBy(() -> bankService.create(teacher, new QuestionRequest(root, "Hai đáp án", 1, null,
                List.of(new ChoiceRequest("a", true), new ChoiceRequest("b", true)), null, null))).isInstanceOf(ApiException.class);

        assertThat(bankService.questions(teacher, filter(root, true, false))).hasSize(2);
        assertThat(bankService.questions(teacher, filter(root, false, false))).extracting(QuestionResponse::id).containsExactly(withKey.id());
        assertThat(bankService.questions(teacher, filter(null, true, true))).extracting(QuestionResponse::id).containsExactly(noKey.id());
        QuestionBankTreeResponse tree = partitionService.list(teacher);
        assertThat(tree.totalQuestionCount()).isEqualTo(2);
        assertThat(tree.totalMissingAnswerCount()).isEqualTo(1);
        assertThat(tree.partitions().getFirst().totalQuestionCount()).isEqualTo(2);

        // points omitted → 10 shared equally
        TestDetailResponse test = testService.saveTest(teacher, null, testRequest("Phân số", classroom.id(), true,
                Test.ResultVisibility.SCORE_ONLY, List.of(new TestQuestionItem(withKey.id(), null), new TestQuestionItem(noKey.id(), null)), false));
        assertThat(test.questions()).extracting(TestQuestionResponse::points)
                .usingElementComparator(BigDecimal::compareTo).containsExactly(new BigDecimal("5"), new BigDecimal("5"));
        assertThat(test.summary().missingAnswerCount()).isEqualTo(1);
        assertThatThrownBy(() -> testService.setStatus(teacher, test.summary().id(), Test.Status.PUBLISHED))
                .isInstanceOf(ApiException.class).hasMessageContaining("Câu 2");

        Long wrongKey = noKey.choices().get(0).id();
        Long rightKey = noKey.choices().get(1).id();
        assertThat(bankService.setAnswer(teacher, noKey.id(), wrongKey).hasAnswer()).isTrue();
        testService.setStatus(teacher, test.summary().id(), Test.Status.PUBLISHED);

        AttemptSessionResponse session = takingService.startForStudent(member[0], test.summary().id());
        for (TakeQuestion q : session.questions()) {
            answer(session, q, q.content().startsWith("1/2") ? "1" : "1/2");
        }
        assertThat(takingService.submit(session.attemptToken()).scoreOutOf10()).isEqualByComparingTo("5.00");
        assertThatThrownBy(() -> testService.replaceQuestions(teacher, test.summary().id(),
                new SaveTestQuestionsRequest(List.of(new TestQuestionItem(withKey.id(), null)), null)))
                .isInstanceOf(ApiException.class); // somebody has started: the list is locked

        // the key was wrong: fix it and regrade
        bankService.setAnswer(teacher, noKey.id(), rightKey);
        RegradeResponse regrade = testService.regradeQuestion(teacher, noKey.id());
        assertThat(regrade.attempts()).isEqualTo(1);
        assertThat(regrade.changedAttempts()).isEqualTo(1);
        assertThat(testService.attempts(teacher, test.summary().id()).getFirst().scoreOutOf10()).isEqualByComparingTo("10.00");
        // used question: the answer key cannot be removed and choices cannot be added
        assertThatThrownBy(() -> bankService.update(teacher, noKey.id(), new QuestionRequest(chapter, "Phân số nào bằng 2/4?", 2, null,
                List.of(new ChoiceRequest("1/3", false), new ChoiceRequest("1/2", false), new ChoiceRequest("2/3", false)), null, null)))
                .isInstanceOf(ApiException.class);

        // deleting: children first, questions move to the chosen partition
        assertThatThrownBy(() -> partitionService.delete(teacher, chapter, root)).isInstanceOf(ApiException.class);
        partitionService.delete(teacher, deepest, null);
        assertThat(partitionService.list(teacher).partitions()).hasSize(4);
    }

    /** Pasted text becomes questions (answers from "Đáp án:" or "*"), and the random picker avoids duplicates. */
    @org.junit.jupiter.api.Test
    void pastedTextAndRandomPick() {
        List<ParsedQuestion> parsed = QuestionTextParser.parse("""
                Câu 1. Phân số nào bằng 1/2?
                A. 2/4   B. 2/3   C. 3/5   D. 1/3
                Đáp án: A
                Lời giải: nhân cả tử và mẫu với 2.

                Câu 2: (-5) + 8 = ?
                A. -3
                *B. 3
                C. 13

                Thủ đô của Việt Nam là
                A. Huế
                B. Hà Nội
                """);
        assertThat(parsed).hasSize(3);
        assertThat(parsed.get(0).choices()).extracting("content").containsExactly("2/4", "2/3", "3/5", "1/3");
        assertThat(parsed.get(0).choices().get(0).correct()).isTrue();
        assertThat(parsed.get(0).explanation()).isEqualTo("nhân cả tử và mẫu với 2.");
        assertThat(parsed.get(1).content()).isEqualTo("(-5) + 8 = ?");
        assertThat(parsed.get(1).choices().get(1).correct()).isTrue();
        assertThat(parsed.get(2).content()).isEqualTo("Thủ đô của Việt Nam là");
        assertThat(parsed.get(2).choices()).noneMatch(c -> c.correct());
        assertThat(parsed.get(2).warnings()).hasSize(1);

        Long teacher = createTeacher("Giáo viên");
        Long partition = partitionService.save(teacher, null, new PartitionRequest("Đề cương", null, null, null)).id();
        List<QuestionResponse> saved = bankService.bulkCreate(teacher, new BulkCreateQuestionsRequest(partition, parsed.stream()
                .map(p -> new QuestionRequest(null, p.content(), null, p.explanation(),
                        p.choices().stream().map(c -> new ChoiceRequest(c.content(), c.correct())).toList(), null, null))
                .toList()));
        assertThat(saved).hasSize(3).allMatch(q -> partition.equals(q.partitionId()));
        assertThat(saved).filteredOn(QuestionResponse::hasAnswer).hasSize(2);

        RandomPickResponse pick = bankService.randomPick(teacher, new RandomPickRequest(
                List.of(new RuleRequest(partition, true, null, 5)), Set.of(saved.getFirst().id())));
        // only questions with an answer key, never an excluded one
        assertThat(pick.questions()).extracting(QuestionResponse::id).containsExactly(saved.get(1).id());
        assertThat(pick.rules().getFirst().availableQuestions()).isEqualTo(2);
        assertThat(pick.shortages()).hasSize(1);
    }

    /** The taking session never contains correct answers, and another teacher cannot read the test. */
    @org.junit.jupiter.api.Test
    void takingSessionNeverRevealsCorrectAnswersAndOtherTeachersCannotReadTests() throws Exception {
        Long teacherA = createTeacher("A");
        Long teacherB = createTeacher("B");
        QuestionResponse question = question(teacherA, null, "1 + 1 = ?", "2", "3");
        TestDetailResponse test = testService.saveTest(teacherA, null, testRequest("Bài A", null, false,
                Test.ResultVisibility.SCORE_ONLY, List.of(new TestQuestionItem(question.id(), null)), true));
        CreatedShareLinkResponse link = testService.createShareLink(teacherA, test.summary().id(), new CreateShareLinkRequest(""));
        String linkToken = link.url().substring(link.url().lastIndexOf('/') + 1);

        String body = mockMvc.perform(post("/api/v1/public/tests/{token}/start", linkToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"passcode\":\"" + link.passcode() + "\",\"takerName\":\"Bình\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("\"correct\"").doesNotContain("isCorrect");

        String tokenB = bearer(teacherB, UserRole.TEACHER);
        mockMvc.perform(get("/api/v1/teacher/tests/{id}", test.summary().id()).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/teacher/questions/{id}", question.id()).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/teacher/tests/{id}/attempts", test.summary().id()).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/teacher/questions").header("Authorization", tokenB))
                .andExpect(jsonPath("$.length()").value(0));
        Long attemptId = testService.attempts(teacherA, test.summary().id()).getFirst().id();
        mockMvc.perform(get("/api/v1/teacher/test-attempts/{id}", attemptId).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
    }

    /** Another teacher can neither see nor use teacher A's partitions, questions and tests through the new endpoints. */
    @org.junit.jupiter.api.Test
    void otherTeachersCannotTouchPartitionsAnswerKeysOrTestQuestions() throws Exception {
        Long teacherA = createTeacher("A");
        Long teacherB = createTeacher("B");
        Long partitionA = partitionService.save(teacherA, null, new PartitionRequest("Của A", null, null, null)).id();
        QuestionResponse questionA = question(teacherA, partitionA, "1 + 1 = ?", "2", "3");
        TestDetailResponse testA = testService.saveTest(teacherA, null, testRequest("Bài A", null, false,
                Test.ResultVisibility.SCORE_ONLY, List.of(new TestQuestionItem(questionA.id(), null)), false));
        Long partitionB = partitionService.save(teacherB, null, new PartitionRequest("Của B", null, null, null)).id();
        TestDetailResponse testB = testService.saveTest(teacherB, null, testRequest("Bài B", null, false,
                Test.ResultVisibility.SCORE_ONLY, null, false));
        String tokenB = bearer(teacherB, UserRole.TEACHER);
        String json = MediaType.APPLICATION_JSON_VALUE;

        mockMvc.perform(get("/api/v1/teacher/question-partitions").header("Authorization", tokenB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.partitions.length()").value(1))
                .andExpect(jsonPath("$.totalQuestionCount").value(0));
        mockMvc.perform(put("/api/v1/teacher/question-partitions/{id}", partitionA).header("Authorization", tokenB)
                        .contentType(json).content("{\"name\":\"Đổi tên\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/teacher/question-partitions").header("Authorization", tokenB)
                        .contentType(json).content("{\"name\":\"Con\",\"parentId\":" + partitionA + "}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/teacher/question-partitions/{id}", partitionA).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/v1/teacher/question-partitions/{id}?moveQuestionsTo={to}", partitionB, partitionA)
                        .header("Authorization", tokenB))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/teacher/questions?partitionId={id}", partitionA).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/v1/teacher/questions/{id}/answer", questionA.id()).header("Authorization", tokenB)
                        .contentType(json).content("{\"choiceId\":" + questionA.choices().get(1).id() + "}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/teacher/questions/{id}/duplicate", questionA.id()).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/teacher/questions/{id}/regrade", questionA.id()).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/teacher/questions/bulk-move").header("Authorization", tokenB)
                        .contentType(json).content("{\"questionIds\":[" + questionA.id() + "],\"partitionId\":" + partitionB + "}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/teacher/questions/bulk").header("Authorization", tokenB)
                        .contentType(json).content("{\"partitionId\":" + partitionA
                                + ",\"questions\":[{\"content\":\"x\",\"choices\":[{\"content\":\"a\",\"correct\":true},{\"content\":\"b\",\"correct\":false}]}]}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/teacher/questions/random-pick").header("Authorization", tokenB)
                        .contentType(json).content("{\"rules\":[{\"partitionId\":" + partitionA + ",\"questionCount\":1}]}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/v1/teacher/tests/{id}/questions", testB.summary().id()).header("Authorization", tokenB)
                        .contentType(json).content("{\"items\":[{\"questionId\":" + questionA.id() + "}]}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/v1/teacher/tests/{id}/questions", testA.summary().id()).header("Authorization", tokenB)
                        .contentType(json).content("{\"items\":[]}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/teacher/questions/parse-text").header("Authorization", tokenB)
                        .contentType(json).content("{\"text\":\"Câu 1. 1+1?\\nA. 2\\nB. 3\\nĐáp án: A\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].choices[0].correct").value(true));
        assertThat(bankService.question(teacherA, questionA.id()).choices().getFirst().correct()).isTrue();
    }

    /** Only students of the class can take a login-only test. */
    @org.junit.jupiter.api.Test
    void studentOfTheClassTakesALoginOnlyTestOthersCannot() {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = createClass(teacher, "Lớp", FeeModel.MONTHLY, 1, LocalDate.now());
        Long[] member = createStudentAccount("Thành viên");
        Long[] outsider = createStudentAccount("Người ngoài");
        enrollAccount(teacher, member[1], classroom.id());
        QuestionResponse question = question(teacher, null, "Trái đất tròn", "Đúng", "Sai");
        TestDetailResponse test = testService.saveTest(teacher, null, testRequest("Chỉ lớp", classroom.id(), true,
                Test.ResultVisibility.SCORE_ONLY, List.of(new TestQuestionItem(question.id(), null)), true));

        assertThat(takingService.studentTests(member[0])).extracting("title").containsExactly("Chỉ lớp");
        assertThat(takingService.studentTests(outsider[0])).isEmpty();
        assertThatThrownBy(() -> takingService.startForStudent(outsider[0], test.summary().id())).isInstanceOf(ApiException.class);
        AttemptSessionResponse session = takingService.startForStudent(member[0], test.summary().id());
        answer(session, session.questions().getFirst(), "Đúng");
        assertThat(takingService.submit(session.attemptToken()).scoreOutOf10()).isEqualByComparingTo("10.00");
        assertThatThrownBy(() -> testService.createShareLink(teacher, test.summary().id(), new CreateShareLinkRequest("")))
                .isInstanceOf(ApiException.class);
    }

    /** Returning by link with the same name (typed differently) continues the unfinished attempt: same attempt, answers kept, token rotated. */
    @org.junit.jupiter.api.Test
    void resumeByLinkKeepsSameAttemptAndAnswers() {
        Long teacher = createTeacher("GV tiếp tục");
        LinkedTest t = linkedTest(teacher, null, "Tiếp tục", 15, null, 1,
                question(teacher, null, "2 + 2 = ?", "4", "3", "5"), question(teacher, null, "3 × 3 = ?", "9", "6", "12"));
        AttemptSessionResponse first = start(t, "Nguyễn An");
        Long attemptId = onlyAttemptId(teacher, t.id());
        answer(first, first.questions().getFirst(), "4");

        AttemptSessionResponse second = takingService.startByLink(t.token(), new StartByLinkRequest("ABC123", "  nguyễn   an "));
        assertThat(second.resumed()).isTrue();
        assertThat(second.attemptToken()).isNotEqualTo(first.attemptToken());
        assertThat(testService.attempts(teacher, t.id())).hasSize(1);
        assertThat(onlyAttemptId(teacher, t.id())).isEqualTo(attemptId);
        assertThat(second.questions().getFirst().selectedChoiceId()).isEqualTo(choiceId(first.questions().getFirst(), "4"));
    }

    /** After a resume the previous token is rejected with 404 for both reading and saving answers. */
    @org.junit.jupiter.api.Test
    void oldTokenIsRejectedAfterResume() {
        Long teacher = createTeacher("GV xoay token");
        LinkedTest t = linkedTest(teacher, null, "Xoay token", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        AttemptSessionResponse first = start(t, "Nguyễn An");
        start(t, "Nguyễn An");

        assertThatThrownBy(() -> takingService.session(first.attemptToken()))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> takingService.saveAnswer(first.attemptToken(),
                new SaveAnswerRequest(first.questions().getFirst().testQuestionId(), choiceId(first.questions().getFirst(), "2"))))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    /** A resumed attempt that is submitted uses the single allowed attempt, so the same name is refused afterwards. */
    @org.junit.jupiter.api.Test
    void resumedAttemptCountsOnceWhenSubmitted() {
        Long teacher = createTeacher("GV nộp");
        LinkedTest t = linkedTest(teacher, null, "Nộp", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        start(t, "Nguyễn An");
        AttemptSessionResponse resumed = start(t, "Nguyễn An");
        takingService.submit(resumed.attemptToken());

        assertThatThrownBy(() -> start(t, "Nguyễn An"))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getMessage()).contains("hết 1 lượt");
                });
    }

    /** An overdue unfinished attempt is submitted automatically and counts; with one attempt allowed the name is refused. */
    @org.junit.jupiter.api.Test
    void overdueAttemptIsSubmittedAndCountsAsUsed() {
        Long teacher = createTeacher("GV quá hạn");
        LinkedTest t = linkedTest(teacher, null, "Quá hạn", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        AttemptSessionResponse first = start(t, "Nguyễn An");
        exec("update learning.test_attempts set deadline_at = now() - interval '5 minutes' where id = ?", onlyAttemptId(teacher, t.id()));

        assertThatThrownBy(() -> start(t, "Nguyễn An"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getMessage()).contains("hết 1 lượt"));
        assertThat(takingService.result(first.attemptToken()).status()).isEqualTo(TestAttempt.Status.GRADED);
    }

    /** With two attempts allowed, an overdue unfinished attempt is graded and the name gets a fresh attempt (not resumed). */
    @org.junit.jupiter.api.Test
    void overdueAttemptDoesNotBlockNewAttemptWhenMoreAllowed() {
        Long teacher = createTeacher("GV quá hạn hai lượt");
        LinkedTest t = linkedTest(teacher, null, "Quá hạn 2", 15, null, 2, question(teacher, null, "1 + 1 = ?", "2", "3"));
        AttemptSessionResponse first = start(t, "Nguyễn An");
        exec("update learning.test_attempts set deadline_at = now() - interval '5 minutes' where id = ?", onlyAttemptId(teacher, t.id()));

        AttemptSessionResponse fresh = start(t, "Nguyễn An");
        assertThat(fresh.resumed()).isFalse();
        assertThat(fresh.attemptToken()).isNotEqualTo(first.attemptToken());
        assertThat(takingService.result(first.attemptToken()).status()).isEqualTo(TestAttempt.Status.GRADED);
        assertThat(testService.attempts(teacher, t.id())).hasSize(2);
    }

    /** A different typed name never resumes another person's unfinished attempt. */
    @org.junit.jupiter.api.Test
    void differentNameStartsNewAttempt() {
        Long teacher = createTeacher("GV tên khác");
        LinkedTest t = linkedTest(teacher, null, "Tên khác", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        start(t, "Nguyễn An");
        AttemptSessionResponse other = start(t, "Trần Bình");
        assertThat(other.resumed()).isFalse();
        assertThat(testService.attempts(teacher, t.id())).hasSize(2);
    }

    /** The same name on another test is a different attempt: nothing is resumed across tests. */
    @org.junit.jupiter.api.Test
    void sameNameOnOtherTestStartsNewAttempt() {
        Long teacher = createTeacher("GV hai bài");
        QuestionResponse q = question(teacher, null, "1 + 1 = ?", "2", "3");
        LinkedTest first = linkedTest(teacher, null, "Bài 1", 15, null, 1, q);
        LinkedTest second = linkedTest(teacher, null, "Bài 2", 15, null, 1, q);
        AttemptSessionResponse firstSession = start(first, "Nguyễn An");
        AttemptSessionResponse secondSession = start(second, "Nguyễn An");
        assertThat(secondSession.resumed()).isFalse();
        assertThat(takingService.session(firstSession.attemptToken()).status()).isEqualTo(TestAttempt.Status.IN_PROGRESS);
    }

    /** An unfinished attempt of a logged-in student is not taken over by an anonymous link taker with the same name. */
    @org.junit.jupiter.api.Test
    void studentAccountAttemptIsNotResumedByLink() {
        Long teacher = createTeacher("GV tài khoản");
        ClassDetailResponse classroom = createClass(teacher, "Lớp HV", FeeModel.MONTHLY, 1, LocalDate.now());
        Long[] account = createStudentAccount("Nguyễn An");
        enrollAccount(teacher, account[1], classroom.id());
        LinkedTest t = linkedTest(teacher, classroom.id(), "Có tài khoản", 15, null, 2, question(teacher, null, "1 + 1 = ?", "2", "3"));
        AttemptSessionResponse studentSession = takingService.startForStudent(account[0], t.id());

        AttemptSessionResponse anonymous = start(t, "Nguyễn An");
        assertThat(anonymous.resumed()).isFalse();
        assertThat(takingService.session(studentSession.attemptToken()).status()).isEqualTo(TestAttempt.Status.IN_PROGRESS);
        assertThat(testService.attempts(teacher, t.id())).hasSize(2);
    }

    /** A logged-in student who starts again while an attempt is unfinished continues it (resumed = true, no new attempt). */
    @org.junit.jupiter.api.Test
    void studentStartResumesUnfinishedAttempt() {
        Long teacher = createTeacher("GV học viên tiếp");
        ClassDetailResponse classroom = createClass(teacher, "Lớp tiếp", FeeModel.MONTHLY, 1, LocalDate.now());
        Long[] account = createStudentAccount("Lê Hoa");
        enrollAccount(teacher, account[1], classroom.id());
        LinkedTest t = linkedTest(teacher, classroom.id(), "HV tiếp", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        takingService.startForStudent(account[0], t.id());

        AttemptSessionResponse again = takingService.startForStudent(account[0], t.id());
        assertThat(again.resumed()).isTrue();
        assertThat(testService.attempts(teacher, t.id())).hasSize(1);
    }

    /** The public entry info carries the server clock so the client can compute the remaining time without trusting its own. */
    @org.junit.jupiter.api.Test
    void entryReturnsServerNow() {
        Long teacher = createTeacher("GV giờ server");
        LinkedTest t = linkedTest(teacher, null, "Giờ server", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        Instant before = Instant.now();
        TestEntryResponse entry = takingService.entry(t.token());
        Instant after = Instant.now();
        assertThat(entry.serverNow()).isNotNull().isBetween(before.minusSeconds(1), after.plusSeconds(1));
    }

    /** The public start endpoint reports resumed = true on the second call and never exposes the correct answer. */
    @org.junit.jupiter.api.Test
    void publicStartResponseMarksResumeAndHidesCorrectAnswers() throws Exception {
        Long teacher = createTeacher("GV API tiếp tục");
        LinkedTest t = linkedTest(teacher, null, "API", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        String body = "{\"passcode\":\"ABC123\",\"takerName\":\"Nguyễn An\"}";
        mockMvc.perform(post("/api/v1/public/tests/{token}/start", t.token()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resumed").value(false));
        String second = mockMvc.perform(post("/api/v1/public/tests/{token}/start", t.token()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resumed").value(true))
                .andReturn().getResponse().getContentAsString();
        assertThat(second).doesNotContain("\"correct\"").doesNotContain("isCorrect");
    }

    /** A wrong passcode cannot resume an unfinished attempt; the right passcode still does. */
    @org.junit.jupiter.api.Test
    void wrongPasscodeCannotResume() {
        Long teacher = createTeacher("GV sai mã");
        LinkedTest t = linkedTest(teacher, null, "Sai mã", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        AttemptSessionResponse first = start(t, "Nguyễn An");
        assertThatThrownBy(() -> takingService.startByLink(t.token(), new StartByLinkRequest("WRONG1", "Nguyễn An")))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        AttemptSessionResponse second = start(t, "Nguyễn An");
        assertThat(second.resumed()).isTrue();
        assertThat(testService.attempts(teacher, t.id())).hasSize(1);
        assertThatThrownBy(() -> takingService.session(first.attemptToken()))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    /** Once the test is closed, an unfinished attempt cannot be resumed (400) and no new attempt is created. */
    @org.junit.jupiter.api.Test
    void closedTestCannotResume() {
        Long teacher = createTeacher("GV đề đóng");
        LinkedTest t = linkedTest(teacher, null, "Đề đóng", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        start(t, "Nguyễn An");
        exec("update learning.tests set closes_at = now() - interval '1 minute' where id = ?", t.id());
        assertThatThrownBy(() -> start(t, "Nguyễn An"))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getMessage()).contains("đã đóng");
                });
        assertThat(testService.attempts(teacher, t.id())).hasSize(1);
    }

    /** Untimed test: an attempt started 4 hours ago is graded and not resumed; one started 1 hour ago is resumed. */
    @org.junit.jupiter.api.Test
    void untimedTestResumesOnlyWithinThreeHours() {
        Long teacher = createTeacher("GV không giờ");
        LinkedTest old = linkedTest(teacher, null, "Không giờ cũ", null, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        AttemptSessionResponse stale = start(old, "Nguyễn An");
        exec("update learning.test_attempts set started_at = now() - interval '4 hours' where id = ?", onlyAttemptId(teacher, old.id()));
        assertThatThrownBy(() -> start(old, "Nguyễn An"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getMessage()).contains("hết 1 lượt"));
        assertThat(takingService.result(stale.attemptToken()).status()).isEqualTo(TestAttempt.Status.GRADED);

        LinkedTest recent = linkedTest(teacher, null, "Không giờ mới", null, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        start(recent, "Nguyễn An");
        exec("update learning.test_attempts set started_at = now() - interval '1 hour' where id = ?", onlyAttemptId(teacher, recent.id()));
        assertThat(start(recent, "Nguyễn An").resumed()).isTrue();
    }

    /** Exporting the same test again to the same component updates its column; the class keeps exactly one column. */
    @org.junit.jupiter.api.Test
    void exportingAgainUpdatesTheSameColumnInsteadOfAddingOne() {
        Scenario s = twoTakersScenario();
        ComponentResponse component = gradebookService.createComponent(s.teacher(), s.classId(), new ComponentRequest("Kiểm tra", new BigDecimal("50"), null, 0));
        testService.match(s.teacher(), attemptIdOf(s.teacher(), s.test().id(), "Nguyễn An"), s.an());
        var first = testService.exportToGradebook(s.teacher(), s.test().id(), new ExportToGradebookRequest(component.id(), null, null));
        assertThat(first.updatedExisting()).isFalse();
        assertThat(first.exportedScores()).isEqualTo(1);

        testService.match(s.teacher(), attemptIdOf(s.teacher(), s.test().id(), "Trần Bình"), s.binh());
        var second = testService.exportToGradebook(s.teacher(), s.test().id(), new ExportToGradebookRequest(component.id(), null, null));
        assertThat(second.updatedExisting()).isTrue();
        assertThat(second.gradeItemId()).isEqualTo(first.gradeItemId());
        assertThat(second.exportedScores()).isEqualTo(2);
        assertThat(gradeColumnCount(s.test().id(), s.classId())).isEqualTo(1);
        assertThat(scoreOf(s.teacher(), s.classId(), s.binh(), second.gradeItemId())).isEqualByComparingTo("10");
    }

    /** A test already holding a column of one component cannot be exported to another component of the same class (409). */
    @org.junit.jupiter.api.Test
    void exportToAnotherComponentIsRefusedWithConflict() {
        Scenario s = twoTakersScenario();
        ComponentResponse first = gradebookService.createComponent(s.teacher(), s.classId(), new ComponentRequest("Kiểm tra", new BigDecimal("50"), null, 0));
        ComponentResponse other = gradebookService.createComponent(s.teacher(), s.classId(), new ComponentRequest("Bài tập", new BigDecimal("50"), null, 1));
        testService.match(s.teacher(), attemptIdOf(s.teacher(), s.test().id(), "Nguyễn An"), s.an());
        testService.exportToGradebook(s.teacher(), s.test().id(), new ExportToGradebookRequest(first.id(), null, null));

        assertThatThrownBy(() -> testService.exportToGradebook(s.teacher(), s.test().id(), new ExportToGradebookRequest(other.id(), null, null)))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
        assertThat(gradeColumnCount(s.test().id(), s.classId())).isEqualTo(1);
    }

    /** After the moved column is soft-deleted, exporting again creates a fresh column instead of updating the deleted one. */
    @org.junit.jupiter.api.Test
    void exportAfterDeletingTheColumnCreatesANewOne() {
        Scenario s = twoTakersScenario();
        ComponentResponse component = gradebookService.createComponent(s.teacher(), s.classId(), new ComponentRequest("Kiểm tra", new BigDecimal("50"), null, 0));
        testService.match(s.teacher(), attemptIdOf(s.teacher(), s.test().id(), "Nguyễn An"), s.an());
        var first = testService.exportToGradebook(s.teacher(), s.test().id(), new ExportToGradebookRequest(component.id(), null, null));
        gradebookService.deleteItem(s.teacher(), first.gradeItemId());

        var again = testService.exportToGradebook(s.teacher(), s.test().id(), new ExportToGradebookRequest(component.id(), null, null));
        assertThat(again.updatedExisting()).isFalse();
        assertThat(again.gradeItemId()).isNotEqualTo(first.gradeItemId());
        assertThat(gradeColumnCount(s.test().id(), s.classId())).isEqualTo(1);
    }

    /** Correcting the answer key after an export lists the test in exportedTests; exporting again refreshes the column scores. */
    @org.junit.jupiter.api.Test
    void regradedScoresAreListedAndRefreshedOnExportAgain() {
        Scenario s = twoTakersScenario();
        ComponentResponse component = gradebookService.createComponent(s.teacher(), s.classId(), new ComponentRequest("Kiểm tra", new BigDecimal("50"), null, 0));
        testService.match(s.teacher(), attemptIdOf(s.teacher(), s.test().id(), "Nguyễn An"), s.an());
        testService.match(s.teacher(), attemptIdOf(s.teacher(), s.test().id(), "Trần Bình"), s.binh());
        var first = testService.exportToGradebook(s.teacher(), s.test().id(), new ExportToGradebookRequest(component.id(), null, null));
        assertThat(scoreOf(s.teacher(), s.classId(), s.an(), first.gradeItemId())).isEqualByComparingTo("0");

        // the key was "4": fix it to "5", so An (answered 5) becomes right and Bình (answered 4) becomes wrong
        bankService.setAnswer(s.teacher(), s.question().id(), s.choiceFive());
        RegradeResponse regrade = testService.regradeQuestion(s.teacher(), s.question().id());
        assertThat(regrade.changedAttempts()).isEqualTo(2);
        assertThat(regrade.exportedTests()).extracting("testId").containsExactly(s.test().id());

        var again = testService.exportToGradebook(s.teacher(), s.test().id(), new ExportToGradebookRequest(component.id(), null, null));
        assertThat(again.updatedExisting()).isTrue();
        assertThat(scoreOf(s.teacher(), s.classId(), s.an(), again.gradeItemId())).isEqualByComparingTo("10");
        assertThat(scoreOf(s.teacher(), s.classId(), s.binh(), again.gradeItemId())).isEqualByComparingTo("0");
    }

    /** The gradebook-exports endpoint lists the one column that holds the test, with the export time from the audit log. */
    @org.junit.jupiter.api.Test
    void gradebookExportsListsTheColumnWithExportTime() {
        Scenario s = twoTakersScenario();
        ComponentResponse component = gradebookService.createComponent(s.teacher(), s.classId(), new ComponentRequest("Kiểm tra", new BigDecimal("50"), null, 0));
        testService.match(s.teacher(), attemptIdOf(s.teacher(), s.test().id(), "Nguyễn An"), s.an());
        var export = testService.exportToGradebook(s.teacher(), s.test().id(), new ExportToGradebookRequest(component.id(), null, null));
        entityManager.flush();

        var exports = testService.gradebookExports(s.teacher(), s.test().id());
        assertThat(exports).hasSize(1);
        assertThat(exports.getFirst().componentId()).isEqualTo(component.id());
        assertThat(exports.getFirst().gradeItemId()).isEqualTo(export.gradeItemId());
        assertThat(exports.getFirst().exportedAt()).isNotNull();
    }

    /** A link taker whose typed name matches the only student of the assigned class is matched automatically (case, spaces ignored). */
    @org.junit.jupiter.api.Test
    void uniqueNameOfAssignedClassIsAutoMatched() throws Exception {
        Long teacher = createTeacher("GV tự ghép");
        ClassDetailResponse classroom = createClass(teacher, "Toán 9", FeeModel.MONTHLY, 500_000, LocalDate.now());
        Long student = createManagedStudent(teacher, "Hoàng Nam", classroom.id());
        LinkedTest test = linkedTest(teacher, classroom.id(), "Tự ghép", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        submitAnswer(test, "  hoàng   NAM ", "2");

        Long attempt = onlyAttemptId(teacher, test.id());
        assertThat(matchedStudentOf(attempt)).isEqualTo(student);
        assertThat(matchedByOf(attempt)).isNull();
        var summary = testService.attempts(teacher, test.id()).getFirst();
        assertThat(summary.autoMatched()).isTrue();
        assertThat(summary.studentName()).isEqualTo("Hoàng Nam");
    }

    /** A name typed in decomposed Unicode form (NFD) is still matched to the student. */
    @org.junit.jupiter.api.Test
    void decomposedUnicodeNameIsAutoMatched() throws Exception {
        Long teacher = createTeacher("GV NFD");
        ClassDetailResponse classroom = createClass(teacher, "Toán 9", FeeModel.MONTHLY, 500_000, LocalDate.now());
        Long student = createManagedStudent(teacher, "Hoàng Nam", classroom.id());
        LinkedTest test = linkedTest(teacher, classroom.id(), "NFD", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        String nfd = java.text.Normalizer.normalize("Hoàng Nam", java.text.Normalizer.Form.NFD);
        submitAnswer(test, nfd, "2");

        assertThat(matchedStudentOf(onlyAttemptId(teacher, test.id()))).isEqualTo(student);
    }

    /** Two students of the assigned class share the typed name: the attempt stays unmatched for the teacher to decide. */
    @org.junit.jupiter.api.Test
    void duplicateNameInClassIsNotAutoMatched() throws Exception {
        Long teacher = createTeacher("GV trùng tên");
        ClassDetailResponse classroom = createClass(teacher, "Toán 9", FeeModel.MONTHLY, 500_000, LocalDate.now());
        createManagedStudent(teacher, "Minh Anh", classroom.id());
        createManagedStudent(teacher, "Minh Anh", classroom.id());
        LinkedTest test = linkedTest(teacher, classroom.id(), "Trùng", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        submitAnswer(test, "Minh Anh", "2");

        Long attempt = attemptIdOf(teacher, test.id(), "Minh Anh");
        assertThat(matchedStudentOf(attempt)).isNull();
        assertThat(testService.attempts(teacher, test.id()).getFirst().autoMatched()).isFalse();
    }

    /** A free link test (not given to any class) never auto-matches, even when the teacher has a student with that name elsewhere. */
    @org.junit.jupiter.api.Test
    void freeLinkTestNeverAutoMatches() throws Exception {
        Long teacher = createTeacher("GV link tự do");
        ClassDetailResponse other = createClass(teacher, "Toán khác", FeeModel.MONTHLY, 500_000, LocalDate.now());
        createManagedStudent(teacher, "Hoàng Nam", other.id());
        LinkedTest test = linkedTest(teacher, null, "Link tự do", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        submitAnswer(test, "Hoàng Nam", "2");

        assertThat(matchedStudentOf(attemptIdOf(teacher, test.id(), "Hoàng Nam"))).isNull();
    }

    /** An attempt auto-finished by the timeout job (overdue, never submitted by the taker) is matched too. */
    @org.junit.jupiter.api.Test
    void overdueAttemptIsAutoMatchedWhenSubmittedByJob() {
        Long teacher = createTeacher("GV hết giờ");
        ClassDetailResponse classroom = createClass(teacher, "Toán 9", FeeModel.MONTHLY, 500_000, LocalDate.now());
        Long student = createManagedStudent(teacher, "Hoàng Nam", classroom.id());
        LinkedTest test = linkedTest(teacher, classroom.id(), "Hết giờ", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        start(test, "Hoàng Nam");
        exec("update learning.test_attempts set deadline_at = now() - interval '1 hour' where id = ?", onlyAttemptId(teacher, test.id()));

        takingService.submitExpired();
        assertThat(matchedStudentOf(onlyAttemptId(teacher, test.id()))).isEqualTo(student);
    }

    /** A manual match by the teacher is never overwritten by auto-match, which reports zero matched. */
    @org.junit.jupiter.api.Test
    void manualMatchIsKeptByAutoMatch() throws Exception {
        Long teacher = createTeacher("GV ghép tay");
        ClassDetailResponse classroom = createClass(teacher, "Toán 9", FeeModel.MONTHLY, 500_000, LocalDate.now());
        createManagedStudent(teacher, "Hoàng Nam", classroom.id());
        Long lan = createManagedStudent(teacher, "Lan", classroom.id());
        LinkedTest test = linkedTest(teacher, classroom.id(), "Ghép tay", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        submitAnswer(test, "Hoàng Nam", "2");
        Long attempt = attemptIdOf(teacher, test.id(), "Hoàng Nam");
        testService.match(teacher, attempt, lan);

        var result = testService.autoMatchAttempts(teacher, test.id());
        assertThat(result.matched()).isZero();
        assertThat(matchedStudentOf(attempt)).isEqualTo(lan);
        assertThat(matchedByOf(attempt)).isEqualTo(teacher);
    }

    /** The auto-match endpoint re-tries unlinked attempts and reports matched and unmatched counts. */
    @org.junit.jupiter.api.Test
    void autoMatchEndpointRetriesUnlinkedAttempts() throws Exception {
        Long teacher = createTeacher("GV chạy lại");
        ClassDetailResponse classroom = createClass(teacher, "Toán 9", FeeModel.MONTHLY, 500_000, LocalDate.now());
        Long student = createManagedStudent(teacher, "Hoàng Nam", classroom.id());
        LinkedTest test = linkedTest(teacher, classroom.id(), "Chạy lại", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        submitAnswer(test, "Hoàng Nam", "2");
        submitAnswer(test, "Người Lạ", "2");
        Long attempt = attemptIdOf(teacher, test.id(), "Hoàng Nam");
        // created before the feature existed: clear the automatic link
        exec("update learning.test_attempts set matched_student_id = null, matched_by_user_id = null where id = ?", attempt);

        mockMvc.perform(post("/api/v1/teacher/tests/{id}/attempts/auto-match", test.id()).header("Authorization", bearer(teacher, UserRole.TEACHER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matched").value(1))
                .andExpect(jsonPath("$.unmatched").value(1));
        assertThat(matchedStudentOf(attempt)).isEqualTo(student);
    }

    /** Another teacher gets 404 from both new endpoints on this test, and its attempts stay unchanged. */
    @org.junit.jupiter.api.Test
    void otherTeacherGets404OnGradebookExportsAndAutoMatch() throws Exception {
        Long teacherA = createTeacher("GV A");
        Long teacherB = createTeacher("GV B");
        ClassDetailResponse classroom = createClass(teacherA, "Toán A", FeeModel.MONTHLY, 500_000, LocalDate.now());
        Long studentA = createManagedStudent(teacherA, "Hoàng Nam", classroom.id());
        LinkedTest test = linkedTest(teacherA, classroom.id(), "Bài A", 15, null, 1, question(teacherA, null, "1 + 1 = ?", "2", "3"));
        submitAnswer(test, "Hoàng Nam", "2");
        Long attempt = onlyAttemptId(teacherA, test.id());
        assertThat(matchedStudentOf(attempt)).isEqualTo(studentA); // auto-matched by teacher A
        String tokenB = bearer(teacherB, UserRole.TEACHER);

        mockMvc.perform(post("/api/v1/teacher/tests/{id}/attempts/auto-match", test.id()).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/teacher/tests/{id}/gradebook-exports", test.id()).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        assertThat(matchedStudentOf(attempt)).isEqualTo(studentA);
        mockMvc.perform(get("/api/v1/teacher/tests/{id}/gradebook-exports", test.id())
                        .header("Authorization", bearer(teacherA, UserRole.TEACHER)))
                .andExpect(status().isOk());
    }

    /** A student of another teacher with the same name, outside the test's class, is never matched to the attempt. */
    @org.junit.jupiter.api.Test
    void sameNameStudentOfOtherTeacherIsNotMatched() throws Exception {
        Long teacherA = createTeacher("GV A tên");
        Long teacherB = createTeacher("GV B tên");
        ClassDetailResponse classA = createClass(teacherA, "Toán A", FeeModel.MONTHLY, 500_000, LocalDate.now());
        ClassDetailResponse classB = createClass(teacherB, "Toán B", FeeModel.MONTHLY, 500_000, LocalDate.now());
        createManagedStudent(teacherA, "An", classA.id());
        createManagedStudent(teacherB, "Hoàng Nam", classB.id());
        LinkedTest test = linkedTest(teacherA, classA.id(), "Bài A tên", 15, null, 1, question(teacherA, null, "1 + 1 = ?", "2", "3"));
        submitAnswer(test, "Hoàng Nam", "2");

        assertThat(matchedStudentOf(attemptIdOf(teacherA, test.id(), "Hoàng Nam"))).isNull();
    }

    /** Two teachers' students and a test with class-assigned takers: helper record for the export scenarios. */
    private record Scenario(Long teacher, Long classId, Long an, Long binh, QuestionResponse question, Long choiceFive, LinkedTest test) {
    }

    /**
     * Teacher with class students "An" and "Bình", one question "2 + 2 = ?" (correct "4") given to the class, and two
     * takers who submitted: "Nguyễn An" answered 5 (wrong), "Trần Bình" answered 4 (right). Not yet matched or exported.
     */
    private Scenario twoTakersScenario() {
        Long teacher = createTeacher("GV chuyển điểm");
        ClassDetailResponse classroom = createClass(teacher, "Toán 8", FeeModel.MONTHLY, 500_000, LocalDate.now());
        Long an = createManagedStudent(teacher, "An", classroom.id());
        Long binh = createManagedStudent(teacher, "Bình", classroom.id());
        QuestionResponse question = question(teacher, null, "2 + 2 = ?", "4", "5");
        LinkedTest test = linkedTest(teacher, classroom.id(), "Kiểm tra 1", 15, null, 1, question);
        AttemptSessionResponse wrong = submitAnswer(test, "Nguyễn An", "5");
        submitAnswer(test, "Trần Bình", "4");
        Long choiceFive = choiceId(wrong.questions().getFirst(), "5");
        return new Scenario(teacher, classroom.id(), an, binh, question, choiceFive, test);
    }

    /** Starts a link attempt with the given typed name, answers the first question with the given text and submits it. */
    private AttemptSessionResponse submitAnswer(LinkedTest test, String name, String answerText) {
        AttemptSessionResponse session = start(test, name);
        answer(session, session.questions().getFirst(), answerText);
        takingService.submit(session.attemptToken());
        return session;
    }

    /** Id of the attempt of the test whose taker name matches (trimmed, case-insensitive), from the teacher's view. */
    private Long attemptIdOf(Long teacher, Long testId, String takerName) {
        return testService.attempts(teacher, testId).stream()
                .filter(a -> a.takerName().strip().equalsIgnoreCase(takerName.strip()))
                .findFirst().orElseThrow().id();
    }

    /** Matched student id of an attempt read straight from the table (flushes pending JPA writes first). */
    private Long matchedStudentOf(Long attemptId) {
        entityManager.flush();
        return jdbc.sql("select matched_student_id from learning.test_attempts where id = ?").params(attemptId)
                .query(Long.class).optional().orElse(null);
    }

    /** Id of the teacher who matched the attempt by hand, or null for an automatic (or no) match. */
    private Long matchedByOf(Long attemptId) {
        entityManager.flush();
        return jdbc.sql("select matched_by_user_id from learning.test_attempts where id = ?").params(attemptId)
                .query(Long.class).optional().orElse(null);
    }

    /** Number of active gradebook columns that hold the test in the class. */
    private long gradeColumnCount(Long testId, Long classId) {
        entityManager.flush();
        return jdbc.sql("select count(*) from learning.grade_items where source_test_id = ? and class_id = ? and deleted_at is null")
                .params(testId, classId).query(Long.class).single();
    }

    /** Score of a student in a gradebook column of the class, read from the gradebook view. */
    private BigDecimal scoreOf(Long teacher, Long classId, Long studentId, Long gradeItemId) {
        return gradebookService.gradebook(teacher, classId).rows().stream()
                .filter(r -> r.studentId().equals(studentId))
                .findFirst().orElseThrow().scores().get(gradeItemId);
    }

    /** Changing an answer from B to C keeps one row whose selected_choice_id is C; grading follows C. */
    @org.junit.jupiter.api.Test
    void changedAnswerIsStoredAsSingleSelectedChoice() {
        Long teacher = createTeacher("GV đổi đáp án");
        QuestionResponse question = question(teacher, null, "2 + 2 = ?", "4", "3", "5");
        LinkedTest test = linkedTest(teacher, null, "Đổi đáp án", 15, null, 1, question);
        AttemptSessionResponse session = start(test, "Học viên đổi ý");
        TakeQuestion taken = session.questions().getFirst();
        answer(session, taken, "3");
        answer(session, taken, "4");
        AttemptResultResponse result = takingService.submit(session.attemptToken());

        entityManager.flush();
        Long attemptId = onlyAttemptId(teacher, test.id());
        assertThat(jdbc.sql("select count(*) from learning.test_attempt_answers where attempt_id = ?").param(attemptId)
                .query(Long.class).single()).isEqualTo(1L);
        assertThat(jdbc.sql("select selected_choice_id from learning.test_attempt_answers where attempt_id = ?").param(attemptId)
                .query(Long.class).single()).isEqualTo(choiceId(taken, "4"));
        assertThat(result.score()).isEqualByComparingTo(result.maxScore());
        assertThat(result.correctCount()).isEqualTo(1);
    }

    /** Per-choice statistics count each picked option once across three attempts and the answered total. */
    @org.junit.jupiter.api.Test
    void statsCountPickedChoicesAcrossAttempts() {
        Long teacher = createTeacher("GV thống kê");
        QuestionResponse question = question(teacher, null, "Thủ đô Việt Nam?", "Hà Nội", "Huế", "Đà Nẵng");
        LinkedTest test = linkedTest(teacher, null, "Thống kê", 15, null, 1, question);
        submitAnswer(test, "Em Một", "Hà Nội");
        submitAnswer(test, "Em Hai", "Hà Nội");
        submitAnswer(test, "Em Ba", "Huế");
        entityManager.flush();

        var q = testService.stats(teacher, test.id()).questions().getFirst();
        assertThat(q.answered()).isEqualTo(3);
        assertThat(q.correct()).isEqualTo(2);
        assertThat(q.choices().stream().filter(c -> c.content().equals("Hà Nội")).findFirst().orElseThrow().count()).isEqualTo(2);
        assertThat(q.choices().stream().filter(c -> c.content().equals("Huế")).findFirst().orElseThrow().count()).isEqualTo(1);
        assertThat(q.choices().stream().filter(c -> c.content().equals("Đà Nẵng")).findFirst().orElseThrow().count()).isZero();
    }

    /** Saving an answer after the teacher closed the test by hand is refused with 409. */
    @org.junit.jupiter.api.Test
    void saveAnswerRejectedAfterManualClose() {
        Long teacher = createTeacher("GV đóng tay");
        LinkedTest t = linkedTest(teacher, null, "Đóng tay", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        AttemptSessionResponse session = start(t, "Nguyễn An");
        testService.setStatus(teacher, t.id(), Test.Status.CLOSED);

        assertThatThrownBy(() -> takingService.saveAnswer(session.attemptToken(),
                new SaveAnswerRequest(session.questions().getFirst().testQuestionId(), choiceId(session.questions().getFirst(), "2"))))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT));
    }

    /** Saving an answer after the test was deleted is refused (409 or 404); the unfinished attempt was graded on delete. */
    @org.junit.jupiter.api.Test
    void saveAnswerRejectedAfterTestDeleted() {
        Long teacher = createTeacher("GV xoá bài");
        LinkedTest t = linkedTest(teacher, null, "Xoá bài", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        AttemptSessionResponse session = start(t, "Nguyễn An");
        testService.deleteTest(teacher, t.id());

        assertThatThrownBy(() -> takingService.saveAnswer(session.attemptToken(),
                new SaveAnswerRequest(session.questions().getFirst().testQuestionId(), choiceId(session.questions().getFirst(), "2"))))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isIn(HttpStatus.CONFLICT, HttpStatus.NOT_FOUND));
        assertThat(takingService.result(session.attemptToken()).status()).isEqualTo(TestAttempt.Status.GRADED);
    }

    /** Autosave works 10 s past closesAt (inside the 30 s grace) and is refused 31 s past closesAt with "đã đóng". */
    @org.junit.jupiter.api.Test
    void saveAnswerRejectedAfterClosesAtPlusGrace() {
        Long teacher = createTeacher("GV hết giờ đóng");
        LinkedTest t = linkedTest(teacher, null, "Hết giờ đóng", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        AttemptSessionResponse session = start(t, "Nguyễn An");
        TakeQuestion q = session.questions().getFirst();
        exec("update learning.tests set closes_at = now() - interval '10 seconds' where id = ?", t.id());
        answer(session, q, "2");

        exec("update learning.tests set closes_at = now() - interval '31 seconds' where id = ?", t.id());
        assertThatThrownBy(() -> takingService.saveAnswer(session.attemptToken(),
                new SaveAnswerRequest(q.testQuestionId(), choiceId(q, "3"))))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.getMessage()).contains("đã đóng");
                });
    }

    /** Closing the test grades every unfinished attempt (SUBMITTED state becomes GRADED) and keeps the saved answers. */
    @org.junit.jupiter.api.Test
    void closingTestSubmitsInProgressAttempts() {
        Long teacher = createTeacher("GV nộp khi đóng");
        LinkedTest t = linkedTest(teacher, null, "Nộp khi đóng", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        AttemptSessionResponse a = start(t, "Nguyễn An");
        AttemptSessionResponse b = start(t, "Trần Bình");
        answer(a, a.questions().getFirst(), "2");

        testService.setStatus(teacher, t.id(), Test.Status.CLOSED);

        AttemptResultResponse resultA = takingService.result(a.attemptToken());
        assertThat(resultA.status()).isEqualTo(TestAttempt.Status.GRADED);
        assertThat(resultA.correctCount()).isEqualTo(1);
        assertThat(takingService.result(b.attemptToken()).status()).isEqualTo(TestAttempt.Status.GRADED);
    }

    /** After-close answers stay hidden while another attempt of the test is still in progress, even past closesAt. */
    @org.junit.jupiter.api.Test
    void afterCloseAnswersHiddenWhileAttemptInProgress() {
        Long teacher = createTeacher("GV đáp án sau đóng");
        QuestionResponse q = question(teacher, null, "1 + 1 = ?", "2", "3");
        TestDetailResponse test = testService.saveTest(teacher, null, testRequest("Sau khi đóng", null, false,
                Test.ResultVisibility.AFTER_CLOSE, List.of(new TestQuestionItem(q.id(), null)), true));
        CreatedShareLinkResponse link = testService.createShareLink(teacher, test.summary().id(), new CreateShareLinkRequest("ABC123"));
        LinkedTest t = new LinkedTest(test.summary().id(), link.url().substring(link.url().lastIndexOf('/') + 1));

        AttemptSessionResponse a = start(t, "Nguyễn An");
        answer(a, a.questions().getFirst(), "2");
        takingService.submit(a.attemptToken());
        AttemptSessionResponse b = start(t, "Trần Bình");
        exec("update learning.tests set closes_at = now() - interval '1 minute' where id = ?", t.id());

        assertThat(takingService.result(a.attemptToken()).questions()).isEmpty();
        takingService.submit(b.attemptToken());
        assertThat(takingService.result(a.attemptToken()).questions()).hasSize(1);
    }

    /** A name in NFD form counts toward the same single-attempt limit as the NFC name. */
    @org.junit.jupiter.api.Test
    void nfdNameCountsTowardSameLimit() {
        Long teacher = createTeacher("GV NFD giới hạn");
        LinkedTest t = linkedTest(teacher, null, "NFD giới hạn", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        submitAnswer(t, "Nguyễn An", "2");
        String nfd = java.text.Normalizer.normalize("Nguyễn An", java.text.Normalizer.Form.NFD);

        assertThatThrownBy(() -> start(t, nfd))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getMessage()).contains("hết 1 lượt"));
    }

    /** A name with zero-width characters inside counts toward the same limit as the plain name. */
    @org.junit.jupiter.api.Test
    void zeroWidthNameCountsTowardSameLimit() {
        Long teacher = createTeacher("GV zero-width");
        LinkedTest t = linkedTest(teacher, null, "Zero width", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        submitAnswer(t, "Trần Bình", "2");

        assertThatThrownBy(() -> start(t, "Trần​ Bình"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getMessage()).contains("hết 1 lượt"));
    }

    /** A link attempt auto-matched to a student of the class uses the student's limit when that student logs in. */
    @org.junit.jupiter.api.Test
    void autoMatchedLinkAttemptsCountTowardStudentLimit() {
        Long teacher = createTeacher("GV ghép giới hạn");
        ClassDetailResponse classroom = createClass(teacher, "Toán 10", FeeModel.MONTHLY, 500_000, LocalDate.now());
        Long[] account = createStudentAccount("Hoàng Nam");
        enrollAccount(teacher, account[1], classroom.id());
        LinkedTest t = linkedTest(teacher, classroom.id(), "Ghép giới hạn", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        submitAnswer(t, "Hoàng Nam", "2");
        assertThat(matchedStudentOf(onlyAttemptId(teacher, t.id()))).isEqualTo(account[1]);

        assertThatThrownBy(() -> takingService.startForStudent(account[0], t.id()))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getMessage()).contains("hết 1 lượt"));
    }

    /** Ten wrong codes from one IP lock only that client: another IP with the right code still gets in. */
    @org.junit.jupiter.api.Test
    void passcodeLockoutIsPerClient() {
        Long teacher = createTeacher("GV khoá theo máy");
        LinkedTest t = linkedTest(teacher, null, "Khoá máy", 15, null, 2, question(teacher, null, "1 + 1 = ?", "2", "3"));
        for (int i = 0; i < 10; i++) {
            assertThatThrownBy(() -> takingService.startByLink(t.token(), new StartByLinkRequest("WRONG1", "Nguyễn An"), "1.1.1.1"))
                    .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        }
        AttemptSessionResponse other = takingService.startByLink(t.token(), new StartByLinkRequest("ABC123", "Nguyễn An"), "2.2.2.2");
        assertThat(other.resumed()).isFalse();
    }

    /** A locked client gets 429 even with the right code, checked through the public endpoint (remote address). */
    @org.junit.jupiter.api.Test
    void passcodeLockedClientGets429EvenWithRightCode() throws Exception {
        Long teacher = createTeacher("GV 429");
        LinkedTest t = linkedTest(teacher, null, "429", 15, null, 2, question(teacher, null, "1 + 1 = ?", "2", "3"));
        for (int i = 0; i < 10; i++) {
            assertThatThrownBy(() -> takingService.startByLink(t.token(), new StartByLinkRequest("WRONG1", "Nguyễn An"), "1.1.1.1"))
                    .isInstanceOf(ApiException.class);
        }
        mockMvc.perform(post("/api/v1/public/tests/{token}/start", t.token()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"passcode\":\"ABC123\",\"takerName\":\"Nguyễn An\"}")
                        .with(r -> {
                            r.setRemoteAddr("1.1.1.1");
                            return r;
                        }))
                .andExpect(status().isTooManyRequests());
    }

    /** Returning by link with the name typed in another case, extra spaces and a zero-width char still resumes the attempt. */
    @org.junit.jupiter.api.Test
    void existingResumeByNameStillWorks() {
        Long teacher = createTeacher("GV hồi quy tiếp tục");
        LinkedTest t = linkedTest(teacher, null, "Hồi quy", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        AttemptSessionResponse first = start(t, "Nguyễn An");
        Long attemptId = onlyAttemptId(teacher, t.id());

        AttemptSessionResponse again = start(t, "  Nguyễn​   AN ");
        assertThat(again.resumed()).isTrue();
        assertThat(onlyAttemptId(teacher, t.id())).isEqualTo(attemptId);
        assertThat(again.attemptToken()).isNotEqualTo(first.attemptToken());
    }

    /** A legacy row stored with zero-width chars, NFD and double spaces still counts toward the name's limit. */
    @org.junit.jupiter.api.Test
    void legacyUnnormalizedNameStillCounted() {
        Long teacher = createTeacher("GV dữ liệu cũ");
        LinkedTest t = linkedTest(teacher, null, "Dữ liệu cũ", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        submitAnswer(t, "Trần Bình", "2");
        String legacy = java.text.Normalizer.normalize("Trần​  Bình", java.text.Normalizer.Form.NFD);
        exec("update learning.test_attempts set taker_name = ? where id = ?", legacy, onlyAttemptId(teacher, t.id()));

        assertThatThrownBy(() -> start(t, "Trần Bình"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getMessage()).contains("hết 1 lượt"));
    }

    /** A name made only of invisible characters is empty after cleaning and is refused with 400. */
    @org.junit.jupiter.api.Test
    void invisibleOnlyNameRejected() {
        Long teacher = createTeacher("GV tên tàng hình");
        LinkedTest t = linkedTest(teacher, null, "Tàng hình", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));

        assertThatThrownBy(() -> takingService.startByLink(t.token(), new StartByLinkRequest("ABC123", "​​")))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
                    assertThat(e.getMessage()).contains("họ tên");
                });
    }

    /**
     * Thirty parallel reservations on one (link, IP) key grant exactly 10 slots; afterwards the service refuses the same IP
     * with 429 (even with the right code) while another IP with the right code still gets in. Parallel HTTP requests
     * cannot be used here: the test transaction is not visible to other threads, so the burst runs on the limiter itself.
     */
    @org.junit.jupiter.api.Test
    void passcodeBurstFromOneIpIsCappedAtLimit() throws Exception {
        Long teacher = createTeacher("GV burst");
        LinkedTest t = linkedTest(teacher, null, "Burst", 15, null, 2, question(teacher, null, "1 + 1 = ?", "2", "3"));
        entityManager.flush();
        Long linkId = jdbc.sql("select id from learning.test_share_links where test_id = ?").param(t.id()).query(Long.class).single();
        String clientKey = "pass:" + linkId + ":9.9.9.9";

        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(30);
        java.util.concurrent.CountDownLatch go = new java.util.concurrent.CountDownLatch(1);
        List<java.util.concurrent.Future<Boolean>> results = new java.util.ArrayList<>();
        for (int i = 0; i < 30; i++) {
            results.add(pool.submit(() -> {
                go.await();
                return limiter.tryAcquire(clientKey, 10, java.time.Duration.ofMinutes(15));
            }));
        }
        go.countDown();
        long granted = 0;
        for (java.util.concurrent.Future<Boolean> f : results) {
            if (f.get(30, java.util.concurrent.TimeUnit.SECONDS)) {
                granted++;
            }
        }
        pool.shutdown();
        assertThat(granted).isEqualTo(10);

        limiter.clear();
        for (int i = 0; i < 10; i++) {
            assertThatThrownBy(() -> takingService.startByLink(t.token(), new StartByLinkRequest("WRONG1", "Nguyễn An"), "9.9.9.9"))
                    .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        }
        assertThatThrownBy(() -> takingService.startByLink(t.token(), new StartByLinkRequest("ABC123", "Nguyễn An"), "9.9.9.9"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS));
        AttemptSessionResponse other = takingService.startByLink(t.token(), new StartByLinkRequest("ABC123", "Nguyễn An"), "8.8.8.8");
        assertThat(other.resumed()).isFalse();
    }

    /** A name whose words are separated by a no-break space counts toward the same single-attempt limit. */
    @org.junit.jupiter.api.Test
    void nbspNameCountsTowardSameLimit() {
        Long teacher = createTeacher("GV NBSP");
        LinkedTest t = linkedTest(teacher, null, "NBSP", 15, null, 1, question(teacher, null, "1 + 1 = ?", "2", "3"));
        submitAnswer(t, "Nguyễn An", "2");

        assertThatThrownBy(() -> start(t, "Nguyễn An"))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getMessage()).contains("hết 1 lượt"));
    }

    /** Test link handle: test id and the raw link token taken from the share URL. */
    private record LinkedTest(Long id, String token) {
    }

    /** Publishes a test (given class or none, timing, attempt limit) with a passcode link "ABC123"; returns its id and token. */
    private LinkedTest linkedTest(Long teacher, Long classId, String title, Integer duration, Instant closesAt, int maxAttempts,
                                  QuestionResponse... questions) {
        List<TestQuestionItem> items = java.util.Arrays.stream(questions).map(q -> new TestQuestionItem(q.id(), null)).toList();
        TestDetailResponse test = testService.saveTest(teacher, null, new TestRequest(title, null, classId, duration, null, closesAt,
                false, maxAttempts, Test.ResultVisibility.SCORE_ONLY, null, false, false, null, items, null, true));
        CreatedShareLinkResponse link = testService.createShareLink(teacher, test.summary().id(), new CreateShareLinkRequest("ABC123"));
        return new LinkedTest(test.summary().id(), link.url().substring(link.url().lastIndexOf('/') + 1));
    }

    /** Starts a link attempt with the passcode "ABC123" and the given typed name. */
    private AttemptSessionResponse start(LinkedTest test, String name) {
        return takingService.startByLink(test.token(), new StartByLinkRequest("ABC123", name));
    }

    /** Id of the only attempt of the test (the teacher's view). */
    private Long onlyAttemptId(Long teacher, Long testId) {
        return testService.attempts(teacher, testId).getFirst().id();
    }

    /** Id of the choice whose text matches, within a question of the taking session. */
    private static Long choiceId(TakeQuestion question, String text) {
        return question.choices().stream().filter(c -> c.content().equals(text)).findFirst().orElseThrow().id();
    }

    /** Runs a raw SQL update that ages a row (deadline or start time), then flushes and clears so later reads see it. */
    private void exec(String sql, Object... params) {
        jdbc.sql(sql).params(params).update();
        entityManager.flush();
        entityManager.clear();
    }

    /** Single-choice question whose first listed text is the correct one. */
    private QuestionResponse question(Long teacher, Long partition, String content, String correct, String... wrong) {
        List<ChoiceRequest> choices = new java.util.ArrayList<>();
        choices.add(new ChoiceRequest(correct, true));
        for (String w : wrong) {
            choices.add(new ChoiceRequest(w, false));
        }
        return bankService.create(teacher, new QuestionRequest(partition, content, 1, null, choices, null, null));
    }

    /** Test settings with an optional question list; publish = publish right away. */
    private static TestRequest testRequest(String title, Long classId, boolean loginOnly, Test.ResultVisibility visibility,
                                           List<TestQuestionItem> questions, boolean publish) {
        return new TestRequest(title, null, classId, 15, null, null, loginOnly, 1, visibility, null, false, false, null,
                questions, null, publish);
    }

    /** Selects the choice with the given text. */
    private void answer(AttemptSessionResponse session, TakeQuestion question, String text) {
        Long choice = question.choices().stream().filter(c -> c.content().equals(text)).findFirst().orElseThrow().id();
        takingService.saveAnswer(session.attemptToken(), new SaveAnswerRequest(question.testQuestionId(), choice));
    }

    /** Builds a .docx in memory: two paragraphs followed by a 2x2 table, so document order can be asserted. */
    private static byte[] buildDocx() throws IOException {
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            doc.createParagraph().createRun().setText("Câu 1. Hãy tính 2 + 2");
            doc.createParagraph().createRun().setText("Đáp án đúng là bao nhiêu");
            XWPFTable table = doc.createTable(2, 2);
            table.getRow(0).getCell(0).setText("Thủ đô Việt Nam");
            table.getRow(0).getCell(1).setText("Hà Nội");
            table.getRow(1).getCell(0).setText("Thủ đô Pháp");
            table.getRow(1).getCell(1).setText("Paris");
            doc.write(out);
            return out.toByteArray();
        }
    }

    /** Builds an empty .docx (no paragraphs, no tables) in memory. */
    private static byte[] buildEmptyDocx() throws IOException {
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            doc.write(out);
            return out.toByteArray();
        }
    }

    /** A teacher uploads a .docx; paragraphs and table rows come back as plain text in document order. */
    @org.junit.jupiter.api.Test
    void teacherGetsParagraphsAndTableTextInDocumentOrder() throws Exception {
        Long teacher = createTeacher("Giáo viên docx");
        MockMultipartFile file = new MockMultipartFile("file", "de.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document", buildDocx());
        mockMvc.perform(multipart("/api/v1/teacher/questions/extract-text").file(file)
                        .header("Authorization", bearer(teacher, UserRole.TEACHER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("Câu 1. Hãy tính 2 + 2"),
                        org.hamcrest.Matchers.containsString("Đáp án đúng là bao nhiêu"),
                        org.hamcrest.Matchers.containsString("Thủ đô Việt Nam\tHà Nội"),
                        org.hamcrest.Matchers.containsString("Thủ đô Pháp\tParis"))));
    }

    /** Text from paragraphs precedes the table, and the table rows keep their own order. */
    @org.junit.jupiter.api.Test
    void extractedTextKeepsDocumentOrder() throws Exception {
        Long teacher = createTeacher("Giáo viên thứ tự");
        MockMultipartFile file = new MockMultipartFile("file", "de.docx", "application/octet-stream", buildDocx());
        String text = mockMvc.perform(multipart("/api/v1/teacher/questions/extract-text").file(file)
                        .header("Authorization", bearer(teacher, UserRole.TEACHER)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(text).containsSubsequence("Câu 1. Hãy tính 2 + 2", "Đáp án đúng", "Thủ đô Việt Nam", "Thủ đô Pháp");
        assertThat(text).doesNotContain(" ");
    }

    /** A .docx with no content is accepted and returns empty text (not an error). */
    @org.junit.jupiter.api.Test
    void emptyDocumentReturnsEmptyText() throws Exception {
        Long teacher = createTeacher("Giáo viên docx rỗng");
        MockMultipartFile file = new MockMultipartFile("file", "trong.docx", "application/octet-stream", buildEmptyDocx());
        mockMvc.perform(multipart("/api/v1/teacher/questions/extract-text").file(file)
                        .header("Authorization", bearer(teacher, UserRole.TEACHER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value(""));
    }

    /** Legacy .doc (by extension) is rejected with 400 and a message telling the teacher to save as .docx. */
    @org.junit.jupiter.api.Test
    void legacyDocExtensionIsRejected() throws Exception {
        Long teacher = createTeacher("Giáo viên doc");
        MockMultipartFile file = new MockMultipartFile("file", "de.doc", "application/msword", buildDocx());
        mockMvc.perform(multipart("/api/v1/teacher/questions/extract-text").file(file)
                        .header("Authorization", bearer(teacher, UserRole.TEACHER)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString(".docx")));
    }

    /** A PDF or any non-Word extension is rejected with 400. */
    @org.junit.jupiter.api.Test
    void nonDocxExtensionIsRejected() throws Exception {
        Long teacher = createTeacher("Giáo viên pdf");
        MockMultipartFile file = new MockMultipartFile("file", "de.pdf", "application/pdf", buildDocx());
        mockMvc.perform(multipart("/api/v1/teacher/questions/extract-text").file(file)
                        .header("Authorization", bearer(teacher, UserRole.TEACHER)))
                .andExpect(status().isBadRequest());
    }

    /** A file named .docx whose bytes are an OLE2 (old .doc) container is rejected with 400, not parsed. */
    @org.junit.jupiter.api.Test
    void oleContainerRenamedToDocxIsRejected() throws Exception {
        Long teacher = createTeacher("Giáo viên giả docx");
        byte[] ole = {(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0, (byte) 0xA1, (byte) 0xB1, 0x1A, (byte) 0xE1, 0, 0, 0, 0};
        MockMultipartFile file = new MockMultipartFile("file", "gia.docx", "application/octet-stream", ole);
        mockMvc.perform(multipart("/api/v1/teacher/questions/extract-text").file(file)
                        .header("Authorization", bearer(teacher, UserRole.TEACHER)))
                .andExpect(status().isBadRequest());
    }

    /** A .docx name with corrupt ZIP content (not an OOXML package) is rejected with 400. */
    @org.junit.jupiter.api.Test
    void corruptZipNamedDocxIsRejected() throws Exception {
        Long teacher = createTeacher("Giáo viên zip hỏng");
        byte[] broken = {0x50, 0x4B, 0x03, 0x04, 1, 2, 3, 4, 5, 6, 7, 8};
        MockMultipartFile file = new MockMultipartFile("file", "hong.docx", "application/octet-stream", broken);
        mockMvc.perform(multipart("/api/v1/teacher/questions/extract-text").file(file)
                        .header("Authorization", bearer(teacher, UserRole.TEACHER)))
                .andExpect(status().isBadRequest());
    }

    /** A zero-byte .docx is rejected with 400 ("Tệp rỗng"). */
    @org.junit.jupiter.api.Test
    void emptyFileIsRejected() throws Exception {
        Long teacher = createTeacher("Giáo viên tệp rỗng");
        MockMultipartFile file = new MockMultipartFile("file", "rong.docx", "application/octet-stream", new byte[0]);
        mockMvc.perform(multipart("/api/v1/teacher/questions/extract-text").file(file)
                        .header("Authorization", bearer(teacher, UserRole.TEACHER)))
                .andExpect(status().isBadRequest());
    }

    /** A student account cannot use the teacher question-bank endpoint (403). */
    @org.junit.jupiter.api.Test
    void studentIsForbiddenFromExtractText() throws Exception {
        Long student = createStudentAccount("Học viên thử")[0];
        MockMultipartFile file = new MockMultipartFile("file", "de.docx", "application/octet-stream", buildDocx());
        mockMvc.perform(multipart("/api/v1/teacher/questions/extract-text").file(file)
                        .header("Authorization", bearer(student, UserRole.STUDENT)))
                .andExpect(status().isForbidden());
    }

    /** Anonymous requests are rejected with 401 before reaching the controller. */
    @org.junit.jupiter.api.Test
    void anonymousIsUnauthorizedForExtractText() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "de.docx", "application/octet-stream", buildDocx());
        mockMvc.perform(multipart("/api/v1/teacher/questions/extract-text").file(file))
                .andExpect(status().isUnauthorized());
    }

    /** Word auto-numbering ("Câu %1." decimal, "%1." upperLetter) is rebuilt into the text; formatCounter formats letters. */
    @org.junit.jupiter.api.Test
    void autoNumberedListsKeepTheirPrefixes() throws Exception {
        byte[] bytes;
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            XWPFNumbering numbering = doc.createNumbering();
            BigInteger questions = addList(numbering, 0, STNumberFormat.DECIMAL, "Câu %1.");
            BigInteger letters = addList(numbering, 1, STNumberFormat.UPPER_LETTER, "%1.");
            for (String text : List.of("Thủ đô Việt Nam?", "2 + 2 = ?")) {
                numbered(doc, questions, text);
                numbered(doc, letters, "Phương án 1");
                numbered(doc, letters, "Phương án 2");
            }
            doc.write(out);
            bytes = out.toByteArray();
        }
        String text = DocxTextExtractor.extract(bytes);
        assertThat(text).contains("Câu 1. Thủ đô Việt Nam?").contains("Câu 2. 2 + 2 = ?")
                .contains("A. Phương án 1").contains("B. Phương án 2").contains("C. Phương án 1");
        assertThat(DocxTextExtractor.formatCounter(2, "upperLetter")).isEqualTo("B");
        assertThat(DocxTextExtractor.formatCounter(2, "lowerLetter")).isEqualTo("B");
        assertThat(DocxTextExtractor.formatCounter(27, "upperLetter")).isEqualTo("AA");
        assertThat(DocxTextExtractor.formatCounter(4, "upperRoman")).isEqualTo("IV");
        assertThat(DocxTextExtractor.formatCounter(3, "decimal")).isEqualTo("3");
        assertThat(DocxTextExtractor.formatCounter(1, "bullet")).isEmpty();
    }

    /** Registers a one-level list definition in the numbering part and returns its numId. */
    private static BigInteger addList(XWPFNumbering numbering, int abstractId, STNumberFormat.Enum format, String levelText) {
        CTAbstractNum abstractNum = CTAbstractNum.Factory.newInstance();
        abstractNum.setAbstractNumId(BigInteger.valueOf(abstractId));
        CTLvl level = abstractNum.addNewLvl();
        level.setIlvl(BigInteger.ZERO);
        level.addNewNumFmt().setVal(format);
        level.addNewLvlText().setVal(levelText);
        BigInteger abstractRef = numbering.addAbstractNum(new XWPFAbstractNum(abstractNum));
        return numbering.addNum(abstractRef);
    }

    /** Adds a paragraph that belongs to the given list at level 0. */
    private static void numbered(XWPFDocument doc, BigInteger numId, String text) {
        XWPFParagraph paragraph = doc.createParagraph();
        paragraph.setNumID(numId);
        paragraph.setNumILvl(BigInteger.ZERO);
        paragraph.createRun().setText(text);
    }

    /** A small .docx whose entries inflate far beyond the allowed size (zip bomb) is rejected with 400. */
    @org.junit.jupiter.api.Test
    void inflatedDocxIsRejected() throws Exception {
        Long teacher = createTeacher("Giáo viên zip bomb");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("word/document.xml"));
            byte[] zeros = new byte[1024 * 1024];
            for (int i = 0; i < 60; i++) {
                zip.write(zeros);
            }
            zip.closeEntry();
        }
        assertThat(out.size()).isLessThan(10 * 1024 * 1024);
        MockMultipartFile file = new MockMultipartFile("file", "bom.docx", "application/octet-stream", out.toByteArray());
        mockMvc.perform(multipart("/api/v1/teacher/questions/extract-text").file(file)
                        .header("Authorization", bearer(teacher, UserRole.TEACHER)))
                .andExpect(status().isBadRequest());
    }

    /** A class test before any attempt: the student's row carries score policy, question count, limits and no resume. */
    @org.junit.jupiter.api.Test
    void studentListShowsPolicyQuestionCountAndNoResumeBeforeStart() throws Exception {
        Long teacher = createTeacher("GV HV 1");
        ClassDetailResponse classroom = createClass(teacher, "Lớp 9A", FeeModel.MONTHLY, 1, LocalDate.now());
        Long[] student = createStudentAccount("Trần Lan");
        enrollAccount(teacher, student[1], classroom.id());
        TestDetailResponse test = classTest(teacher, classroom.id(), "Bài LATEST", 2, Test.ScorePolicy.LATEST, threeQuestions(teacher));

        StudentTestResponse row = rowOf(takingService.studentTests(student[0]), test.summary().id());
        assertThat(row.scorePolicy()).isEqualTo(Test.ScorePolicy.LATEST);
        assertThat(row.questionCount()).isEqualTo(3);
        assertThat(row.maxAttempts()).isEqualTo(2);
        assertThat(row.attemptsUsed()).isZero();
        assertThat(row.resumable()).isFalse();
        assertThat(row.canStart()).isTrue();
        mockMvc.perform(get("/api/v1/student/tests").header("Authorization", bearer(student[0], UserRole.STUDENT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].scorePolicy").value("LATEST"))
                .andExpect(jsonPath("$[0].questionCount").value(3))
                .andExpect(jsonPath("$[0].resumable").value(false));
    }

    /** A started but unfinished attempt makes the row resumable and still allows starting (continue) again. */
    @org.junit.jupiter.api.Test
    void unfinishedAttemptIsResumable() {
        Long teacher = createTeacher("GV HV 2");
        ClassDetailResponse classroom = createClass(teacher, "Lớp 9B", FeeModel.MONTHLY, 1, LocalDate.now());
        Long[] student = createStudentAccount("Phạm Minh");
        enrollAccount(teacher, student[1], classroom.id());
        TestDetailResponse test = classTest(teacher, classroom.id(), "Bài dở", 2, Test.ScorePolicy.HIGHEST, threeQuestions(teacher));
        takingService.startForStudent(student[0], test.summary().id());

        StudentTestResponse row = rowOf(takingService.studentTests(student[0]), test.summary().id());
        assertThat(row.resumable()).isTrue();
        assertThat(row.lastStatus()).isEqualTo(TestAttempt.Status.IN_PROGRESS);
        assertThat(row.canStart()).isTrue();
        assertThat(row.attemptsUsed()).isEqualTo(1);
    }

    /** An unfinished attempt past its deadline is not resumable; with one attempt allowed it counts as used, so no start. */
    @org.junit.jupiter.api.Test
    void overdueUnfinishedAttemptIsNotResumableAndUsesTheLastAttempt() {
        Long teacher = createTeacher("GV HV 3");
        ClassDetailResponse classroom = createClass(teacher, "Lớp 9C", FeeModel.MONTHLY, 1, LocalDate.now());
        Long[] student = createStudentAccount("Đỗ Hương");
        enrollAccount(teacher, student[1], classroom.id());
        TestDetailResponse test = classTest(teacher, classroom.id(), "Quá hạn 1 lượt", 1, Test.ScorePolicy.HIGHEST, threeQuestions(teacher));
        takingService.startForStudent(student[0], test.summary().id());
        exec("update learning.test_attempts set deadline_at = now() - interval '5 minutes' where id = ?",
                onlyAttemptId(teacher, test.summary().id()));

        StudentTestResponse row = rowOf(takingService.studentTests(student[0]), test.summary().id());
        assertThat(row.resumable()).isFalse();
        assertThat(row.canStart()).isFalse();
        assertThat(row.attemptsUsed()).isEqualTo(1);
        assertThatThrownBy(() -> takingService.startForStudent(student[0], test.summary().id())).isInstanceOf(ApiException.class);
    }

    /** With two attempts allowed, an overdue unfinished attempt is not resumed: the row can start and the start creates a new attempt. */
    @org.junit.jupiter.api.Test
    void overdueUnfinishedAttemptAllowsNewAttemptWhenMoreAllowed() {
        Long teacher = createTeacher("GV HV 4");
        ClassDetailResponse classroom = createClass(teacher, "Lớp 9D", FeeModel.MONTHLY, 1, LocalDate.now());
        Long[] student = createStudentAccount("Vũ Đức");
        enrollAccount(teacher, student[1], classroom.id());
        TestDetailResponse test = classTest(teacher, classroom.id(), "Quá hạn 2 lượt", 2, Test.ScorePolicy.HIGHEST, threeQuestions(teacher));
        AttemptSessionResponse first = takingService.startForStudent(student[0], test.summary().id());
        exec("update learning.test_attempts set deadline_at = now() - interval '5 minutes' where id = ?",
                onlyAttemptId(teacher, test.summary().id()));

        StudentTestResponse row = rowOf(takingService.studentTests(student[0]), test.summary().id());
        assertThat(row.resumable()).isFalse();
        assertThat(row.canStart()).isTrue();

        AttemptSessionResponse fresh = takingService.startForStudent(student[0], test.summary().id());
        assertThat(fresh.resumed()).isFalse();
        assertThat(fresh.attemptToken()).isNotEqualTo(first.attemptToken());
        assertThat(takingService.result(first.attemptToken()).status()).isEqualTo(TestAttempt.Status.GRADED);
        assertThat(testService.attempts(teacher, test.summary().id())).hasSize(2);
    }

    /** A submitted attempt shows as GRADED with the full score out of 10, is not resumable, and a second attempt is still allowed. */
    @org.junit.jupiter.api.Test
    void submittedAttemptShowsScoreAndAllowsSecondAttempt() {
        Long teacher = createTeacher("GV HV 5");
        ClassDetailResponse classroom = createClass(teacher, "Lớp 9E", FeeModel.MONTHLY, 1, LocalDate.now());
        Long[] student = createStudentAccount("Ngô Bảo");
        enrollAccount(teacher, student[1], classroom.id());
        TestDetailResponse test = classTest(teacher, classroom.id(), "Nộp rồi", 2, Test.ScorePolicy.LATEST, threeQuestions(teacher));
        AttemptSessionResponse session = takingService.startForStudent(student[0], test.summary().id());
        answerAllCorrect(session);
        takingService.submit(session.attemptToken());

        StudentTestResponse row = rowOf(takingService.studentTests(student[0]), test.summary().id());
        assertThat(row.attemptsUsed()).isEqualTo(1);
        assertThat(row.lastStatus()).isEqualTo(TestAttempt.Status.GRADED);
        assertThat(row.lastScoreOutOf10()).isEqualByComparingTo("10.00");
        assertThat(row.resumable()).isFalse();
        assertThat(row.canStart()).isTrue();
    }

    /** Once the attempts are used up (submitted, limit 1), the row cannot start and the start endpoint refuses with 400. */
    @org.junit.jupiter.api.Test
    void usedUpAttemptsCannotStartAgain() throws Exception {
        Long teacher = createTeacher("GV HV 6");
        ClassDetailResponse classroom = createClass(teacher, "Lớp 9G", FeeModel.MONTHLY, 1, LocalDate.now());
        Long[] student = createStudentAccount("Mai Anh");
        enrollAccount(teacher, student[1], classroom.id());
        TestDetailResponse test = classTest(teacher, classroom.id(), "Hết lượt", 1, Test.ScorePolicy.HIGHEST, threeQuestions(teacher));
        AttemptSessionResponse session = takingService.startForStudent(student[0], test.summary().id());
        answerAllCorrect(session);
        takingService.submit(session.attemptToken());

        StudentTestResponse row = rowOf(takingService.studentTests(student[0]), test.summary().id());
        assertThat(row.canStart()).isFalse();
        assertThat(row.resumable()).isFalse();
        mockMvc.perform(post("/api/v1/student/tests/{id}/start", test.summary().id())
                        .header("Authorization", bearer(student[0], UserRole.STUDENT)))
                .andExpect(status().isBadRequest());
    }

    /** Tenant: a student who is not in the class neither sees the test in the list nor can start it (404); the other student's attempt result is 404. */
    @org.junit.jupiter.api.Test
    void studentOutsideTheClassSeesAndStartsNothing() throws Exception {
        Long teacher = createTeacher("GV HV tenant");
        ClassDetailResponse classroom = createClass(teacher, "Lớp kín", FeeModel.MONTHLY, 1, LocalDate.now());
        Long[] member = createStudentAccount("Thành viên lớp");
        Long[] outsider = createStudentAccount("Ngoài lớp");
        enrollAccount(teacher, member[1], classroom.id());
        TestDetailResponse test = classTest(teacher, classroom.id(), "Chỉ lớp kín", 2, Test.ScorePolicy.HIGHEST, threeQuestions(teacher));
        AttemptSessionResponse session = takingService.startForStudent(member[0], test.summary().id());
        answerAllCorrect(session);
        Long memberAttempt = onlyAttemptId(teacher, test.summary().id());

        assertThat(takingService.studentTests(outsider[0])).isEmpty();
        assertThat(takingService.studentTests(member[0])).extracting(StudentTestResponse::testId).containsExactly(test.summary().id());
        mockMvc.perform(get("/api/v1/student/tests").header("Authorization", bearer(outsider[0], UserRole.STUDENT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(post("/api/v1/student/tests/{id}/start", test.summary().id())
                        .header("Authorization", bearer(outsider[0], UserRole.STUDENT)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/student/test-attempts/{id}/result", memberAttempt)
                        .header("Authorization", bearer(outsider[0], UserRole.STUDENT)))
                .andExpect(status().isNotFound());
    }

    /** Only students of the class can see the test; the list endpoint rejects a teacher token and requires login. */
    @org.junit.jupiter.api.Test
    void studentEndpointsRequireStudentRoleAndLogin() throws Exception {
        Long teacher = createTeacher("GV HV role");
        mockMvc.perform(get("/api/v1/student/tests"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/student/tests").header("Authorization", bearer(teacher, UserRole.TEACHER)))
                .andExpect(status().isForbidden());
    }

    /** Test settings for a class-only test with the given score policy and attempt limit; each question is worth 2 points. */
    private TestDetailResponse classTest(Long teacher, Long classId, String title, int maxAttempts, Test.ScorePolicy policy,
                                         QuestionResponse... questions) {
        List<TestQuestionItem> items = java.util.Arrays.stream(questions).map(q -> new TestQuestionItem(q.id(), new BigDecimal("2"))).toList();
        return testService.saveTest(teacher, null, new TestRequest(title, null, classId, 15, null, null, true, maxAttempts,
                Test.ResultVisibility.SCORE_ONLY, null, false, false, policy, items, null, true));
    }

    /** Three single-choice questions whose correct answers are known to {@link #answerAllCorrect}. */
    private QuestionResponse[] threeQuestions(Long teacher) {
        return new QuestionResponse[]{
                question(teacher, null, "2 + 2 = ?", "4", "3", "5"),
                question(teacher, null, "3 × 3 = ?", "9", "6", "12"),
                question(teacher, null, "10 : 2 = ?", "5", "2", "8")};
    }

    /** Answers every question of the session with its correct choice and leaves the attempt unsubmitted. */
    private void answerAllCorrect(AttemptSessionResponse session) {
        java.util.Map<String, String> correct = java.util.Map.of("2 + 2 = ?", "4", "3 × 3 = ?", "9", "10 : 2 = ?", "5");
        for (TakeQuestion q : session.questions()) {
            answer(session, q, correct.get(q.content()));
        }
    }

    /** The row of the given test in a student's list; fails when the test is not listed. */
    private static StudentTestResponse rowOf(List<StudentTestResponse> rows, Long testId) {
        return rows.stream().filter(r -> r.testId().equals(testId)).findFirst().orElseThrow();
    }

    /** Filter on a partition (null = all) with sub-partitions, optionally only questions missing their answer key. */
    private static QuestionFilter filter(Long partition, boolean includeChildren, boolean missingAnswer) {
        return new QuestionFilter(partition, includeChildren, false, missingAnswer, null, null, null, null);
    }
}
