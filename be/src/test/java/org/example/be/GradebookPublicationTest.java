package org.example.be;

import jakarta.persistence.EntityManager;
import org.example.be.auth.entity.UserRole;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.dto.grading.GradingDtos.ComponentRequest;
import org.example.be.dto.grading.GradingDtos.ComponentResponse;
import org.example.be.dto.grading.GradingDtos.SaveScoresRequest;
import org.example.be.dto.grading.GradingDtos.ScoreItem;
import org.example.be.dto.grading.GradingDtos.StudentGradesResponse;
import org.example.be.dto.reporting.ReportingDtos.MonthlyReportSummary;
import org.example.be.entity.finance.FeeModel;
import org.example.be.exception.ApiException;
import org.example.be.service.grading.GradebookService;
import org.example.be.service.reporting.MonthlyReportService;
import org.example.be.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Module G publication rules: the final grade is published only when every component is, it is hidden automatically
 * when a component is hidden or added, students never see a hidden-derivable score, and other teachers get 404.
 */
class GradebookPublicationTest extends IntegrationTest {

    @Autowired
    private GradebookService gradebookService;
    @Autowired
    private MonthlyReportService monthlyReportService;
    @Autowired
    private JdbcClient jdbc;
    @Autowired
    private EntityManager entityManager;

    /** A graded class: components "Miệng" (30%, score 8) and "Thi" (70%, score 7) → final 7.30 once both are published. */
    private record Graded(Long teacher, Long classId, Long oral, Long exam, Long enrollment, Long studentUser, Long studentId) {
    }

    /** Creates a teacher, a class starting on {@code start}, one enrolled student account and the two scored components. */
    private Graded graded(LocalDate start) {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = createClass(teacher, "Toán 6A", FeeModel.MONTHLY, 500_000, start);
        Long[] student = createStudentAccount("Bình");
        enrollAccount(teacher, student[1], classroom.id(), start);
        Long enrollment = teacherStudentService.roster(teacher, classroom.id()).getFirst().enrollmentId();
        ComponentResponse oral = gradebookService.createComponent(teacher, classroom.id(),
                new ComponentRequest("Miệng", new BigDecimal("30"), null, 0));
        ComponentResponse exam = gradebookService.createComponent(teacher, classroom.id(),
                new ComponentRequest("Thi", new BigDecimal("70"), null, 1));
        gradebookService.saveScores(teacher, classroom.id(), new SaveScoresRequest(List.of(
                new ScoreItem(oral.items().getFirst().id(), enrollment, new BigDecimal("8")),
                new ScoreItem(exam.items().getFirst().id(), enrollment, new BigDecimal("7")))));
        return new Graded(teacher, classroom.id(), oral.id(), exam.id(), enrollment, student[0], student[1]);
    }

    /** Monday three weeks ago: a past class start so that its first month has sessions in the past. */
    private static LocalDate pastMonday() {
        return LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(3);
    }

    /** Publishes both components of the graded class (the final grade is still hidden). */
    private void publishAll(Graded g) {
        gradebookService.setPublished(g.teacher(), g.oral(), true);
        gradebookService.setPublished(g.teacher(), g.exam(), true);
    }

    /** Publishing the final grade is rejected with 400 while a component is still hidden, and the message names it. */
    @Test
    void finalGradeCannotBePublishedWhileAComponentIsHidden() {
        Graded g = graded(pastMonday());
        gradebookService.setPublished(g.teacher(), g.exam(), true);

        assertThatThrownBy(() -> gradebookService.setFinalPublished(g.teacher(), g.classId(), true))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Miệng");
        assertThat(gradebookService.gradebook(g.teacher(), g.classId()).finalGradePublished()).isFalse();
    }

    /** With every component published, the final grade can be published and the student sees the score. */
    @Test
    void studentSeesFinalScoreOnlyAfterEveryComponentAndTheFinalGradeArePublished() {
        Graded g = graded(pastMonday());
        publishAll(g);
        gradebookService.setFinalPublished(g.teacher(), g.classId(), true);

        StudentGradesResponse grades = gradebookService.forStudent(g.studentId()).getFirst();
        assertThat(grades.finalGradePublished()).isTrue();
        assertThat(grades.finalScore()).isEqualByComparingTo("7.30");
        assertThat(gradebookService.gradebook(g.teacher(), g.classId()).rows().getFirst().finalScore())
                .isEqualByComparingTo("7.30");
    }

    /** Hiding one component auto-hides the published final grade, so the student no longer sees a score. */
    @Test
    void hidingAComponentAutoHidesThePublishedFinalGrade() {
        Graded g = graded(pastMonday());
        publishAll(g);
        gradebookService.setFinalPublished(g.teacher(), g.classId(), true);

        gradebookService.setPublished(g.teacher(), g.oral(), false);

        assertThat(gradebookService.gradebook(g.teacher(), g.classId()).finalGradePublished()).isFalse();
        StudentGradesResponse grades = gradebookService.forStudent(g.studentId()).getFirst();
        assertThat(grades.finalGradePublished()).isFalse();
        assertThat(grades.finalScore()).isNull();
        assertThat(grades.passed()).isNull();
    }

    /** Adding a new component (always unpublished) auto-hides a published final grade. */
    @Test
    void addingAComponentAutoHidesThePublishedFinalGrade() {
        Graded g = graded(pastMonday());
        publishAll(g);
        gradebookService.setFinalPublished(g.teacher(), g.classId(), true);
        // make room for a 10% component so the total stays at 100%
        gradebookService.updateComponent(g.teacher(), g.exam(), new ComponentRequest("Thi", new BigDecimal("60"), null, 1));

        gradebookService.createComponent(g.teacher(), g.classId(), new ComponentRequest("Bổ sung", new BigDecimal("10"), null, 2));

        assertThat(gradebookService.gradebook(g.teacher(), g.classId()).finalGradePublished()).isFalse();
        assertThat(gradebookService.forStudent(g.studentId()).getFirst().finalScore()).isNull();
    }

    /** Even when the flag is set in the database while a component is hidden, the view hides the final score. */
    @Test
    void viewHidesFinalScoreWhenAComponentIsHiddenEvenIfTheFlagIsSet() {
        Graded g = graded(pastMonday());
        publishAll(g);
        gradebookService.setFinalPublished(g.teacher(), g.classId(), true);
        entityManager.flush();
        // bypass the service: hide the component directly, leaving the final-grade flag TRUE
        jdbc.sql("update learning.grade_components set is_published = false where id = :id").param("id", g.oral()).update();
        entityManager.clear();

        List<BigDecimal> visible = jdbc.sql("select distinct published_final_score from learning.student_visible_grades_view where enrollment_id = :e")
                .param("e", g.enrollment()).query(BigDecimal.class).list();
        assertThat(visible).hasSize(1);
        assertThat(visible.getFirst()).isNull();
        assertThat(gradebookService.forStudent(g.studentId()).getFirst().finalScore()).isNull();
    }

    /** When every component is published, the view exposes the same final score as the gradebook. */
    @Test
    void viewExposesFinalScoreWhenEveryComponentIsPublished() {
        Graded g = graded(pastMonday());
        publishAll(g);
        gradebookService.setFinalPublished(g.teacher(), g.classId(), true);
        entityManager.flush();

        List<BigDecimal> visible = jdbc.sql("select distinct published_final_score from learning.student_visible_grades_view where enrollment_id = :e")
                .param("e", g.enrollment()).query(BigDecimal.class).list();
        assertThat(visible).hasSize(1);
        assertThat(visible.getFirst()).isEqualByComparingTo("7.30");
    }

    /** The monthly report snapshot reads the final score from the view, so a hidden final score is not stored. */
    @Test
    void monthlyReportDoesNotStoreAHiddenFinalScore() {
        LocalDate monday = pastMonday();
        Graded g = graded(monday);
        publishAll(g);
        gradebookService.setFinalPublished(g.teacher(), g.classId(), true);
        entityManager.flush();
        jdbc.sql("update learning.grade_components set is_published = false where id = :id").param("id", g.oral()).update();
        entityManager.clear();

        List<MonthlyReportSummary> reports = monthlyReportService.generate(g.teacher(), g.classId(), monday.withDayOfMonth(1));

        assertThat(reports).hasSize(1);
        assertThat(reports.getFirst().finalScore()).isNull();
    }

    /** A teacher B gets 404 when publishing A's final grade or component; A's publication state is unchanged. */
    @Test
    void otherTeacherGets404AndCannotPublishOrHideAnotherTeachersGrades() throws Exception {
        Graded g = graded(pastMonday());
        publishAll(g);
        gradebookService.setFinalPublished(g.teacher(), g.classId(), true);
        String tokenB = bearer(createTeacher("Giáo viên B"), UserRole.TEACHER);

        mockMvc.perform(post("/api/v1/teacher/classes/{id}/final-grade/publish", g.classId())
                        .header("Authorization", tokenB).param("published", "true"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/teacher/grade-components/{id}/publish", g.oral())
                        .header("Authorization", tokenB).param("published", "false"))
                .andExpect(status().isNotFound());

        assertThat(gradebookService.gradebook(g.teacher(), g.classId()).finalGradePublished()).isTrue();
        assertThat(gradebookService.gradebook(g.teacher(), g.classId()).components())
                .allMatch(ComponentResponse::published);
    }

    /** A student's grades endpoint lists only the student's own classes, never another student's class. */
    @Test
    void studentGradesEndpointListsOnlyOwnClasses() throws Exception {
        LocalDate monday = pastMonday();
        Graded first = graded(monday);
        Graded second = graded(monday);
        publishAll(first);
        gradebookService.setFinalPublished(first.teacher(), first.classId(), true);
        publishAll(second);
        gradebookService.setFinalPublished(second.teacher(), second.classId(), true);

        mockMvc.perform(get("/api/v1/student/grades").header("Authorization", bearer(second.studentUser(), UserRole.STUDENT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].classId").value(not(hasItem(first.classId().intValue()))));
        mockMvc.perform(get("/api/v1/student/grades").header("Authorization", bearer(first.studentUser(), UserRole.STUDENT)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].classId").value(hasItem(first.classId().intValue())));
    }

    /** A student token cannot publish grades (403) and a request without a token is rejected (401). */
    @Test
    void studentCannotPublishGradesAndAnonymousIsRejected() throws Exception {
        Graded g = graded(pastMonday());

        mockMvc.perform(post("/api/v1/teacher/classes/{id}/final-grade/publish", g.classId())
                        .header("Authorization", bearer(g.studentUser(), UserRole.STUDENT)).param("published", "true"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/teacher/classes/{id}/final-grade/publish", g.classId())
                        .param("published", "true"))
                .andExpect(status().isUnauthorized());
    }
}
