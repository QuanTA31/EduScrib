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
import org.example.be.dto.assessment.AssessmentDtos.TestQuestionItem;
import org.example.be.dto.assessment.AssessmentDtos.TestQuestionResponse;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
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

    /** Filter on a partition (null = all) with sub-partitions, optionally only questions missing their answer key. */
    private static QuestionFilter filter(Long partition, boolean includeChildren, boolean missingAnswer) {
        return new QuestionFilter(partition, includeChildren, false, missingAnswer, null, null, null, null);
    }
}
