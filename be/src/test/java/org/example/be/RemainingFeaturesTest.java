package org.example.be;

import org.example.be.dto.administration.AdminDtos.DeletionRequestResponse;
import org.example.be.dto.administration.AdminDtos.FeedbackResponse;
import org.example.be.dto.administration.AdminDtos.SubmitFeedbackRequest;
import org.example.be.dto.administration.AdminDtos.UpdateFeedbackRequest;
import org.example.be.entity.administration.PersonalDataDeletionRequest;
import org.example.be.entity.administration.UserFeedback;
import org.example.be.service.administration.DataDeletionRequestService;
import org.example.be.service.administration.FeedbackService;
import org.example.be.auth.entity.AccountStatus;
import org.example.be.auth.entity.User;
import org.example.be.auth.entity.UserRole;
import org.example.be.auth.repository.UserRepository;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.exception.ApiException;
import org.example.be.dto.finance.FinanceDtos.DiscountRequest;
import org.example.be.dto.finance.FinanceDtos.GenerateInvoicesRequest;
import org.example.be.dto.finance.FinanceDtos.InvoiceResponse;
import org.example.be.entity.finance.EnrollmentDiscount;
import org.example.be.entity.finance.FeeModel;
import org.example.be.service.finance.ClassDiscountService;
import org.example.be.service.finance.InvoiceService;
import org.example.be.dto.grading.GradingDtos.ComponentRequest;
import org.example.be.dto.grading.GradingDtos.ComponentResponse;
import org.example.be.dto.grading.GradingDtos.GradeTemplateResponse;
import org.example.be.dto.grading.GradingDtos.SaveScoresRequest;
import org.example.be.dto.grading.GradingDtos.ScoreItem;
import org.example.be.service.grading.GradeTemplateService;
import org.example.be.service.grading.GradebookService;
import org.example.be.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** V8 features: class discounts, score notes, grade templates, deletion requests, feedback duplicates / screenshots. */
class RemainingFeaturesTest extends IntegrationTest {

    @Autowired
    private ClassDiscountService classDiscountService;
    @Autowired
    private InvoiceService invoiceService;
    @Autowired
    private GradebookService gradebookService;
    @Autowired
    private GradeTemplateService templateService;
    @Autowired
    private DataDeletionRequestService deletionService;
    @Autowired
    private FeedbackService feedbackService;
    @Autowired
    private UserRepository userRepository;

    /** A class-wide discount is billed on every student's invoice; another teacher cannot read or add one. */
    @Test
    void classDiscountAppliesToEveryInvoiceAndIsTenantIsolated() throws Exception {
        Long teacher = createTeacher("Cô Giảm Giá");
        LocalDate start = LocalDate.now().withDayOfMonth(1);
        ClassDetailResponse classroom = createClass(teacher, "Toán tháng", FeeModel.MONTHLY, 500_000, start);
        createManagedStudent(teacher, "An", classroom.id());
        createManagedStudent(teacher, "Bình", classroom.id());
        classDiscountService.add(teacher, classroom.id(),
                new DiscountRequest(EnrollmentDiscount.Type.FIXED_AMOUNT, 100_000L, "Khai giảng", start, null));

        List<InvoiceResponse> invoices = invoiceService.generate(teacher,
                new GenerateInvoicesRequest(classroom.id(), start, start.plusMonths(1).minusDays(1))).invoices();
        assertThat(invoices).hasSize(2).allSatisfy(i -> {
            assertThat(i.discountAmount()).isEqualTo(100_000);
            assertThat(i.totalAmount()).isEqualTo(400_000);
        });

        Long other = createTeacher("Thầy Khác");
        assertThatThrownBy(() -> classDiscountService.list(other, classroom.id())).isInstanceOf(ApiException.class);
        mockMvc.perform(post("/api/v1/teacher/classes/{id}/discounts", classroom.id())
                        .header("Authorization", bearer(other, UserRole.TEACHER)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"discountType\":\"PERCENTAGE\",\"discountValue\":10,\"validFrom\":\"" + start + "\"}"))
                .andExpect(status().isNotFound());
    }

    /** Notes travel with scores, reach students only once published, and templates recreate a structure elsewhere. */
    @Test
    void scoreNotesAndGradeTemplates() {
        Long teacher = createTeacher("Cô Bảng Điểm");
        ClassDetailResponse classA = createClass(teacher, "Lớp A", FeeModel.MONTHLY, 500_000, LocalDate.now());
        ClassDetailResponse classB = createClass(teacher, "Lớp B", FeeModel.MONTHLY, 500_000, LocalDate.now());
        Long[] student = createStudentAccount("Chi");
        enrollAccount(teacher, student[1], classA.id());
        Long enrollmentId = teacherStudentService.roster(teacher, classA.id()).getFirst().enrollmentId();
        ComponentResponse oral = gradebookService.createComponent(teacher, classA.id(), new ComponentRequest("Miệng", new BigDecimal("40"), null, 0));
        gradebookService.createComponent(teacher, classA.id(), new ComponentRequest("Thi", new BigDecimal("60"), null, 1));
        Long itemId = oral.items().getFirst().id();

        gradebookService.saveScores(teacher, classA.id(), new SaveScoresRequest(List.of(
                new ScoreItem(itemId, enrollmentId, new BigDecimal("8"), "Phát biểu tốt"))));
        assertThat(gradebookService.gradebook(teacher, classA.id()).rows().getFirst().notes()).containsEntry(itemId, "Phát biểu tốt");
        assertThat(gradebookService.forStudent(student[1]).getFirst().components().getFirst().items()).isEmpty();
        gradebookService.setPublished(teacher, oral.id(), true);
        assertThat(gradebookService.forStudent(student[1]).getFirst().components().getFirst().items().getFirst().note())
                .isEqualTo("Phát biểu tốt");
        // Score-only updates keep the note
        gradebookService.saveScores(teacher, classA.id(), new SaveScoresRequest(List.of(new ScoreItem(itemId, enrollmentId, new BigDecimal("9")))));
        assertThat(gradebookService.gradebook(teacher, classA.id()).rows().getFirst().notes()).containsEntry(itemId, "Phát biểu tốt");

        GradeTemplateResponse template = templateService.saveFromClass(teacher, classA.id(), "Mẫu 2 đầu điểm");
        assertThat(template.componentCount()).isEqualTo(2);
        assertThat(template.totalWeightPercent()).isEqualByComparingTo("100");
        templateService.applyToClass(teacher, classB.id(), template.id());
        assertThat(gradebookService.gradebook(teacher, classB.id()).components()).extracting(ComponentResponse::componentName)
                .containsExactly("Miệng", "Thi");
        assertThatThrownBy(() -> templateService.applyToClass(teacher, classB.id(), template.id())).isInstanceOf(ApiException.class);

        Long other = createTeacher("Thầy Khác");
        assertThat(templateService.list(other)).isEmpty();
        ClassDetailResponse otherClass = createClass(other, "Lớp C", FeeModel.MONTHLY, 500_000, LocalDate.now());
        assertThatThrownBy(() -> templateService.applyToClass(other, otherClass.id(), template.id())).isInstanceOf(ApiException.class);
    }

    /** Request → admin completes → account soft-deleted with a restorable cleanup case; one open request at a time. */
    @Test
    void deletionRequestFlow() throws Exception {
        Long adminId = jdbcAdminId();
        Long[] student = createStudentAccount("Dũng");
        DeletionRequestResponse request = deletionService.submit(student[0], "Không học nữa");
        assertThatThrownBy(() -> deletionService.submit(student[0], null)).isInstanceOf(ApiException.class);

        Long other = createTeacher("Người khác");
        assertThatThrownBy(() -> deletionService.cancel(other, request.id())).isInstanceOf(ApiException.class);
        mockMvc.perform(get("/api/v1/admin/deletion-requests").header("Authorization", bearer(other, UserRole.TEACHER)))
                .andExpect(status().isForbidden());

        DeletionRequestResponse done = deletionService.complete(adminId, request.id(), null);
        assertThat(done.status()).isEqualTo(PersonalDataDeletionRequest.Status.COMPLETED);
        User user = userRepository.findById(student[0]).orElseThrow();
        assertThat(user.getDeletedAt()).isNotNull();
        assertThat(user.getAccountStatus()).isEqualTo(AccountStatus.DISABLED);
    }

    /** Merged duplicates follow the original's status; screenshots are only readable by their submitter and the admin. */
    @Test
    void feedbackDuplicatesAndScreenshots() throws Exception {
        Long teacher = createTeacher("Cô Góp Ý");
        Long teacher2 = createTeacher("Thầy Góp Ý");
        FeedbackResponse original = feedbackService.submit(teacher,
                new SubmitFeedbackRequest(UserFeedback.Type.BUG_REPORT, "Lỗi lưu lịch", "Không lưu được", "/app/schedule"), "JUnit");
        FeedbackResponse copy = feedbackService.submit(teacher2,
                new SubmitFeedbackRequest(UserFeedback.Type.BUG_REPORT, "Lịch không lưu", "Giống trên", "/app/schedule"), "JUnit");
        feedbackService.markDuplicate(copy.id(), original.id());
        feedbackService.update(original.id(), new UpdateFeedbackRequest(UserFeedback.Status.RESOLVED, null));
        assertThat(feedbackService.search(null, null, true)).filteredOn(f -> f.id().equals(copy.id())).singleElement()
                .satisfies(f -> assertThat(f.status()).isEqualTo(UserFeedback.Status.RESOLVED));
        assertThat(feedbackService.search(null, null)).noneMatch(f -> f.id().equals(copy.id()));

        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};
        mockMvc.perform(multipart("/api/v1/feedback/{id}/screenshots", original.id())
                        .file(new MockMultipartFile("file", "shot.png", "image/png", png))
                        .header("Authorization", bearer(teacher2, UserRole.TEACHER)))
                .andExpect(status().isNotFound());
        Long fileId = feedbackService.attachScreenshot(teacher, original.id(), "shot.png", "image/png", png);
        mockMvc.perform(get("/api/v1/feedback/{id}/screenshots/{fileId}", original.id(), fileId)
                        .header("Authorization", bearer(teacher2, UserRole.TEACHER)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/admin/feedback/{id}/screenshots/{fileId}", original.id(), fileId)
                        .header("Authorization", bearer(jdbcAdminId(), UserRole.ADMIN)))
                .andExpect(status().isOk());
        assertThatThrownBy(() -> feedbackService.attachScreenshot(teacher, original.id(), "x.gif", "image/gif", png))
                .isInstanceOf(ApiException.class);
    }

    /** Id of the single admin account. */
    private Long jdbcAdminId() {
        return userRepository.findAll().stream().filter(u -> u.getRole() == UserRole.ADMIN).findFirst().orElseThrow().getId();
    }
}
