package org.example.be;

import org.example.be.auth.entity.UserRole;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.dto.grading.GradingDtos.ComponentRequest;
import org.example.be.dto.grading.GradingDtos.ComponentResponse;
import org.example.be.dto.grading.GradingDtos.GradebookResponse;
import org.example.be.entity.finance.FeeModel;
import org.example.be.entity.grading.GradeComponent.PeriodType;
import org.example.be.exception.ApiException;
import org.example.be.service.grading.GradeTemplateService;
import org.example.be.service.grading.GradebookService;
import org.example.be.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Grading periods on grade components: create/update, copy rules and tenant isolation. */
class GradeComponentPeriodTest extends IntegrationTest {

    @Autowired
    private GradebookService gradebookService;
    @Autowired
    private GradeTemplateService templateService;

    private Long teacher;
    private ClassDetailResponse classroom;

    /** A teacher with one empty class. */
    @BeforeEach
    void setUp() {
        teacher = createTeacher("Cô Kỳ");
        classroom = createClass(teacher, "Lớp kỳ", FeeModel.PER_SESSION, 100_000, LocalDate.of(2026, 9, 1));
    }

    private ComponentResponse createMonth() {
        return gradebookService.createComponent(teacher, classroom.id(), new ComponentRequest("Điểm tháng 9",
                new BigDecimal("50"), null, 0, null, null, PeriodType.MONTH, LocalDate.of(2026, 9, 17), null));
    }

    /** Creating with a month stores normalized dates and shows the label in the grade book. */
    @Test
    void createStoresNormalizedPeriod() {
        ComponentResponse created = createMonth();
        assertThat(created.periodType()).isEqualTo(PeriodType.MONTH);
        assertThat(created.periodStart()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(created.periodEnd()).isEqualTo(LocalDate.of(2026, 9, 30));
        assertThat(created.periodLabel()).isEqualTo("Tháng 09/2026");
        ComponentResponse read = gradebookService.gradebook(teacher, classroom.id()).components().getFirst();
        assertThat(read.periodType()).isEqualTo(PeriodType.MONTH);
        assertThat(read.periodStart()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(read.periodLabel()).isEqualTo("Tháng 09/2026");
    }

    /** Invalid periods are rejected with 400 and nothing is created. */
    @Test
    void invalidPeriodIsRejected() {
        ComponentRequest noEnd = new ComponentRequest("A", new BigDecimal("10"), null, 0, null, null,
                PeriodType.COURSE, LocalDate.of(2026, 9, 1), null);
        ComponentRequest reversed = new ComponentRequest("B", new BigDecimal("10"), null, 0, null, null,
                PeriodType.COURSE, LocalDate.of(2026, 9, 10), LocalDate.of(2026, 9, 1));
        ComponentRequest noAnchor = new ComponentRequest("C", new BigDecimal("10"), null, 0, null, null,
                PeriodType.WEEK, null, null);
        for (ComponentRequest bad : new ComponentRequest[]{noEnd, reversed, noAnchor}) {
            assertThatThrownBy(() -> gradebookService.createComponent(teacher, classroom.id(), bad))
                    .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        }
        assertThat(gradebookService.gradebook(teacher, classroom.id()).components()).isEmpty();
    }

    /** Updating with a null period type keeps the existing period. */
    @Test
    void updateWithNullTypeKeepsPeriod() {
        ComponentResponse created = createMonth();
        ComponentResponse updated = gradebookService.updateComponent(teacher, created.id(),
                new ComponentRequest("Đổi tên", new BigDecimal("60"), null, 0));
        assertThat(updated.periodType()).isEqualTo(PeriodType.MONTH);
        assertThat(updated.periodLabel()).isEqualTo("Tháng 09/2026");
    }

    /** Updating to a quarter then to NONE changes then clears the period. */
    @Test
    void updateChangesThenClearsPeriod() {
        ComponentResponse created = createMonth();
        ComponentResponse quarter = gradebookService.updateComponent(teacher, created.id(), new ComponentRequest("Q",
                new BigDecimal("50"), null, 0, null, null, PeriodType.QUARTER, LocalDate.of(2026, 11, 2), null));
        assertThat(quarter.periodStart()).isEqualTo(LocalDate.of(2026, 10, 1));
        assertThat(quarter.periodEnd()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(quarter.periodLabel()).isEqualTo("Quý 4/2026");
        ComponentResponse none = gradebookService.updateComponent(teacher, created.id(), new ComponentRequest("Q",
                new BigDecimal("50"), null, 0, null, null, PeriodType.NONE, null, null));
        assertThat(none.periodType()).isEqualTo(PeriodType.NONE);
        assertThat(none.periodStart()).isNull();
        assertThat(none.periodEnd()).isNull();
        assertThat(none.periodLabel()).isNull();
    }

    /** Copying structure from another class or applying a template does not carry periods. */
    @Test
    void copyAndTemplateDoNotCarryPeriod() {
        createMonth();
        ClassDetailResponse target1 = createClass(teacher, "Đích 1", FeeModel.PER_SESSION, 100_000, LocalDate.of(2026, 9, 1));
        GradebookResponse copied = gradebookService.copyStructure(teacher, target1.id(), classroom.id());
        assertThat(copied.components()).hasSize(1);
        assertThat(copied.components()).allSatisfy(c -> {
            assertThat(c.periodType()).isEqualTo(PeriodType.NONE);
            assertThat(c.periodStart()).isNull();
            assertThat(c.periodEnd()).isNull();
        });

        Long templateId = templateService.saveFromClass(teacher, classroom.id(), "Mẫu kỳ").id();
        ClassDetailResponse target2 = createClass(teacher, "Đích 2", FeeModel.PER_SESSION, 100_000, LocalDate.of(2026, 9, 1));
        GradebookResponse applied = templateService.applyToClass(teacher, target2.id(), templateId);
        assertThat(applied.components()).hasSize(1);
        assertThat(applied.components()).allSatisfy(c -> {
            assertThat(c.periodType()).isEqualTo(PeriodType.NONE);
            assertThat(c.periodStart()).isNull();
        });
    }

    /** Old-style JSON without period fields still works: create gives NONE, update keeps the period. */
    @Test
    void oldFrontendBodiesStillWork() throws Exception {
        String token = bearer(teacher, UserRole.TEACHER);
        mockMvc.perform(post("/api/v1/teacher/classes/{id}/grade-components", classroom.id()).header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"componentName\":\"A\",\"weightPercent\":10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.periodType").value("NONE"));
        Long monthId = createMonth().id();
        mockMvc.perform(put("/api/v1/teacher/grade-components/{id}", monthId).header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"componentName\":\"B\",\"weightPercent\":20}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.periodType").value("MONTH"));
    }

    /** Another teacher gets 404 when updating a component with a period, and it stays unchanged. */
    @Test
    void otherTeacherGets404() throws Exception {
        Long componentId = createMonth().id();
        Long other = createTeacher("Thầy B");
        mockMvc.perform(put("/api/v1/teacher/grade-components/{id}", componentId).header("Authorization", bearer(other, UserRole.TEACHER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"componentName\":\"Hack\",\"weightPercent\":10,\"periodType\":\"YEAR\",\"periodStart\":\"2026-01-01\"}"))
                .andExpect(status().isNotFound());
        ComponentResponse after = gradebookService.gradebook(teacher, classroom.id()).components().getFirst();
        assertThat(after.componentName()).isEqualTo("Điểm tháng 9");
        assertThat(after.periodType()).isEqualTo(PeriodType.MONTH);
    }
}
