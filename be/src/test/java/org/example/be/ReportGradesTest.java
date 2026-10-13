package org.example.be;

import org.example.be.auth.entity.UserRole;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.dto.grading.GradingDtos.ComponentRequest;
import org.example.be.dto.grading.GradingDtos.ComponentResponse;
import org.example.be.dto.grading.GradingDtos.GradebookResponse;
import org.example.be.dto.grading.GradingDtos.GradebookRow;
import org.example.be.dto.grading.GradingDtos.ItemRequest;
import org.example.be.dto.grading.GradingDtos.SaveScoresRequest;
import org.example.be.dto.grading.GradingDtos.ScoreItem;
import org.example.be.dto.reporting.ReportingDtos.ExportRequest;
import org.example.be.dto.reporting.ReportingDtos.ExportResponse;
import org.example.be.dto.reporting.ReportingDtos.TemplateResponse;
import org.example.be.entity.finance.FeeModel;
import org.example.be.entity.grading.GradeComponent.PeriodType;
import org.example.be.entity.reporting.ReportExport;
import org.example.be.entity.reporting.ReportTemplate;
import org.example.be.exception.ApiException;
import org.example.be.service.grading.GradebookService;
import org.example.be.service.reporting.ExcelTemplateEngine.SheetGrid;
import org.example.be.service.reporting.ReportDataService;
import org.example.be.service.reporting.ReportDataService.ReportData;
import org.example.be.service.reporting.ReportDataService.ReportParams;
import org.example.be.service.reporting.ReportTemplateService;
import org.example.be.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import jakarta.persistence.EntityManager;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** GRADES report source: choosing grade components in order, period keys, empty cells, 400/404 and tenant isolation. */
class ReportGradesTest extends IntegrationTest {

    @Autowired
    private GradebookService gradebookService;
    @Autowired
    private ReportDataService dataService;
    @Autowired
    private ReportTemplateService templateService;
    @Autowired
    private EntityManager entityManager;

    private Long teacher;
    private ClassDetailResponse classroom;
    private Long c1;
    private Long c2;
    private Long c3;

    /** Three students and three components (two monthly, one without period) with partial scores. */
    @BeforeEach
    void setUp() {
        teacher = createTeacher("Cô Điểm");
        classroom = createClass(teacher, "Lớp điểm", FeeModel.PER_SESSION, 100_000, LocalDate.of(2026, 9, 1));
        createManagedStudent(teacher, "An", classroom.id());
        createManagedStudent(teacher, "Bình", classroom.id());
        createManagedStudent(teacher, "Chi", classroom.id());
        ComponentResponse comp1 = gradebookService.createComponent(teacher, classroom.id(), new ComponentRequest("Điểm tháng 9",
                new BigDecimal("40"), null, 0, null, null, PeriodType.MONTH, LocalDate.of(2026, 9, 10), null));
        ComponentResponse comp2 = gradebookService.createComponent(teacher, classroom.id(), new ComponentRequest("Điểm tháng 10",
                new BigDecimal("40"), null, 1, null, null, PeriodType.MONTH, LocalDate.of(2026, 10, 10), null));
        ComponentResponse comp3 = gradebookService.createComponent(teacher, classroom.id(),
                new ComponentRequest("Miệng", new BigDecimal("20"), null, 2));
        c1 = comp1.id();
        c2 = comp2.id();
        c3 = comp3.id();
        Long c1Item2 = gradebookService.addItem(teacher, c1, new ItemRequest("Cột 2", null)).id();
        Long c1Item1 = gradebookService.gradebook(teacher, classroom.id()).components().stream()
                .filter(c -> c.id().equals(c1)).findFirst().orElseThrow().items().getFirst().id();
        Long c2Item = firstItem(c2);
        Long c3Item = firstItem(c3);

        GradebookResponse book = gradebookService.gradebook(teacher, classroom.id());
        Long an = enrollment(book, "An");
        Long binh = enrollment(book, "Bình");
        Long chi = enrollment(book, "Chi");
        List<ScoreItem> scores = new ArrayList<>(List.of(
                score(c1Item1, an, "8"),
                score(c2Item, an, "6"),
                score(c1Item1, binh, "9"), score(c1Item2, binh, "6"),
                score(c1Item1, chi, "10"), score(c1Item2, chi, "10"), score(c2Item, chi, "5"), score(c3Item, chi, "5")));
        gradebookService.saveScores(teacher, classroom.id(), new SaveScoresRequest(scores));
        entityManager.flush();
    }

    private Long firstItem(Long componentId) {
        return gradebookService.gradebook(teacher, classroom.id()).components().stream()
                .filter(c -> c.id().equals(componentId)).findFirst().orElseThrow().items().getFirst().id();
    }

    private static Long enrollment(GradebookResponse book, String name) {
        return book.rows().stream().filter(r -> r.displayName().equals(name)).map(GradebookRow::enrollmentId).findFirst().orElseThrow();
    }

    private static ScoreItem score(Long itemId, Long enrollmentId, String value) {
        return new ScoreItem(itemId, enrollmentId, new BigDecimal(value), null);
    }

    private ReportData load(List<Long> ids) {
        return dataService.load(teacher, ReportTemplate.DataSource.GRADES, new ReportParams(classroom.id(), null, null, null, ids));
    }

    private static Map<String, Object> row(ReportData data, String name) {
        return data.rows().stream().filter(r -> name.equals(r.get("row.student_name"))).findFirst().orElseThrow();
    }

    private static void assertStatus(Runnable action, HttpStatus expected) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.getStatus()).isEqualTo(expected));
    }

    private TemplateResponse uploadSample() {
        return templateService.upload(teacher, "Bảng điểm", null, ReportTemplate.DataSource.GRADES, "bd.xlsx",
                templateService.sample(ReportTemplate.DataSource.GRADES).content());
    }

    /** Chosen components fill the slots in chosen order with periods; partial scores average; missing scores stay empty. */
    @Test
    void chosenComponentsFillSlotsInOrder() {
        ReportData data = load(List.of(c2, c1));
        assertThat(data.singles().get("component_1.name")).isEqualTo("Điểm tháng 10");
        assertThat(data.singles().get("component_1.period")).isEqualTo("Tháng 10/2026");
        assertThat(data.singles().get("component_2.name")).isEqualTo("Điểm tháng 9");
        assertThat(data.singles().get("component_2.period")).isEqualTo("Tháng 09/2026");
        assertThat(data.singles().get("component_3.name")).isNull();
        Map<String, Object> an = row(data, "An");
        assertThat((BigDecimal) an.get("row.component_1")).isEqualByComparingTo("6.00");
        assertThat((BigDecimal) an.get("row.component_2")).isEqualByComparingTo("8.00");
        Map<String, Object> binh = row(data, "Bình");
        assertThat(binh.get("row.component_1")).isNull();
        assertThat((BigDecimal) binh.get("row.component_2")).isEqualByComparingTo("7.50");
    }

    /** The final score is not recomputed for the chosen subset. */
    @Test
    void finalScoreIsNotRecomputed() {
        BigDecimal all = (BigDecimal) row(load(null), "Chi").get("row.final_score");
        BigDecimal subset = (BigDecimal) row(load(List.of(c1)), "Chi").get("row.final_score");
        assertThat(all).isEqualByComparingTo("7.00");
        assertThat(subset).isEqualByComparingTo("7.00");
    }

    /** Null or empty ids keep the old behaviour: slots follow the grade book order. */
    @Test
    void nullOrEmptyIdsUseGradebookOrder() {
        for (List<Long> ids : Arrays.<List<Long>>asList(null, List.of())) {
            ReportData data = load(ids);
            assertThat(data.singles().get("component_1.name")).isEqualTo("Điểm tháng 9");
            assertThat(data.singles().get("component_2.name")).isEqualTo("Điểm tháng 10");
            assertThat(data.singles().get("component_3.name")).isEqualTo("Miệng");
            assertThat(data.singles().get("component_3.period")).isNull();
        }
    }

    /** Duplicate, more than 10, or null ids are rejected with 400. */
    @Test
    void invalidIdListIsRejected() {
        assertStatus(() -> load(List.of(c1, c1)), HttpStatus.BAD_REQUEST);
        List<Long> eleven = new ArrayList<>();
        for (long i = 1; i <= 11; i++) {
            eleven.add(100_000 + i);
        }
        assertStatus(() -> load(eleven), HttpStatus.BAD_REQUEST);
        assertStatus(() -> load(Arrays.asList(c1, null)), HttpStatus.BAD_REQUEST);
    }

    /** Components of another class, another teacher or deleted ones give 404. */
    @Test
    void foreignOrDeletedComponentIs404() {
        ClassDetailResponse otherClass = createClass(teacher, "Lớp khác", FeeModel.PER_SESSION, 100_000, LocalDate.of(2026, 9, 1));
        Long inOtherClass = gradebookService.createComponent(teacher, otherClass.id(), new ComponentRequest("Khác", new BigDecimal("10"), null, 0)).id();
        assertStatus(() -> load(List.of(inOtherClass)), HttpStatus.NOT_FOUND);

        Long other = createTeacher("Thầy B");
        ClassDetailResponse bClass = createClass(other, "Lớp B", FeeModel.PER_SESSION, 100_000, LocalDate.of(2026, 9, 1));
        Long ofB = gradebookService.createComponent(other, bClass.id(), new ComponentRequest("B", new BigDecimal("10"), null, 0)).id();
        assertStatus(() -> load(List.of(ofB)), HttpStatus.NOT_FOUND);

        gradebookService.deleteComponent(teacher, c3);
        entityManager.flush();
        assertStatus(() -> load(List.of(c3)), HttpStatus.NOT_FOUND);
    }

    /** The sample template is valid and the preview shows the periods with components in chosen order. */
    @Test
    void sampleTemplatePreviewFollowsChosenOrder() {
        TemplateResponse template = uploadSample();
        assertThat(template.validationStatus()).isEqualTo(ReportTemplate.Validation.VALID);
        List<SheetGrid> sheets = templateService.preview(teacher, template.id(), new ExportRequest(classroom.id(), null, null, null, List.of(c2, c1)));
        List<String> cells = sheets.getFirst().rows().stream().flatMap(List::stream).toList();
        assertThat(cells).contains("Tháng 10/2026", "Tháng 09/2026");
        assertThat(cells.indexOf("Điểm tháng 10")).isGreaterThanOrEqualTo(0).isLessThan(cells.indexOf("Điểm tháng 9"));
    }

    /** Export records the chosen count; the 4-argument request still succeeds. */
    @Test
    void exportSucceedsWithAndWithoutComponentIds() {
        TemplateResponse template = uploadSample();
        ExportResponse chosen = templateService.export(teacher, template.id(), new ExportRequest(classroom.id(), null, null, null, List.of(c2, c1)));
        assertThat(chosen.status()).isEqualTo(ReportExport.Status.SUCCEEDED);
        assertThat(chosen.parametersLabel()).contains("2 đầu điểm");
        ExportResponse plain = templateService.export(teacher, template.id(), new ExportRequest(classroom.id(), null, null, null));
        assertThat(plain.status()).isEqualTo(ReportExport.Status.SUCCEEDED);
    }

    /** Another teacher using their own component ids against teacher A's class gets 404 on preview and export. */
    @Test
    void otherTeacherGets404() throws Exception {
        TemplateResponse templateOfA = uploadSample();
        Long other = createTeacher("Thầy B");
        ClassDetailResponse bClass = createClass(other, "Lớp B", FeeModel.PER_SESSION, 100_000, LocalDate.of(2026, 9, 1));
        Long ofB = gradebookService.createComponent(other, bClass.id(), new ComponentRequest("B", new BigDecimal("10"), null, 0)).id();
        String body = "{\"classId\":" + classroom.id() + ",\"componentIds\":[" + ofB + "]}";
        String token = bearer(other, UserRole.TEACHER);
        for (String path : new String[]{"preview", "exports"}) {
            mockMvc.perform(post("/api/v1/teacher/report-templates/{id}/" + path, templateOfA.id()).header("Authorization", token)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isNotFound());
        }
    }

    /** The placeholder guide lists component_N.period for N = 1..10. */
    @Test
    void guideListsPeriodKeys() {
        List<String> keys = ReportDataService.SPECS.get(ReportTemplate.DataSource.GRADES).singles().stream()
                .map(ReportDataService.Field::key).toList();
        for (int i = 1; i <= 10; i++) {
            assertThat(keys).contains("component_" + i + ".period");
        }
    }
}
