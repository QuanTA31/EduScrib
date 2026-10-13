package org.example.be;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.example.be.auth.entity.UserRole;
import org.example.be.dto.classroom.ClassroomDtos.AttendanceItem;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.dto.classroom.ClassroomDtos.MarkAttendanceRequest;
import org.example.be.dto.classroom.ClassroomDtos.SessionResponse;
import org.example.be.entity.classroom.SessionAttendance;
import org.example.be.service.classroom.SessionService;
import org.example.be.entity.finance.FeeModel;
import org.example.be.dto.material.MaterialDtos.MaterialResponse;
import org.example.be.dto.material.MaterialDtos.ShareRequest;
import org.example.be.service.material.MaterialService;
import org.example.be.dto.reporting.ReportingDtos.ExportRequest;
import org.example.be.dto.reporting.ReportingDtos.ExportResponse;
import org.example.be.dto.reporting.ReportingDtos.MonthlyReportSummary;
import org.example.be.dto.reporting.ReportingDtos.TemplateResponse;
import org.example.be.entity.reporting.ReportExport;
import org.example.be.entity.reporting.ReportTemplate;
import org.example.be.service.reporting.ExcelTemplateEngine;
import org.example.be.service.reporting.MonthlyReportService;
import org.example.be.service.reporting.ReportTemplateService;
import org.example.be.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Module R (Excel templates), Module 5 (monthly reports), Module 2 (materials). */
class ReportsAndMaterialsTest extends IntegrationTest {

    @Autowired
    private ReportTemplateService templateService;
    @Autowired
    private MonthlyReportService monthlyReportService;
    @Autowired
    private MaterialService materialService;
    @Autowired
    private SessionService sessionService;

    /** A {{row.*}} template row is repeated per record and typed values stay numbers in the output. */
    @Test
    void templateRowIsRepeatedPerRecordAndTypedValuesStayNumbers() throws IOException {
        byte[] template;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("A");
            sheet.createRow(0).createCell(0).setCellValue("Lớp: {{class.name}}");
            var row = sheet.createRow(2);
            row.createCell(0).setCellValue("{{row.stt}}");
            row.createCell(1).setCellValue("{{row.student_name}}");
            row.createCell(2).setCellValue("{{row.present}}");
            row.createCell(3).setCellFormula("C3*2");
            sheet.createRow(4).createCell(0).setCellValue("Tổng: {{row_count}}");
            wb.write(out);
            template = out.toByteArray();
        }
        byte[] filled = ExcelTemplateEngine.fill(template, Map.of("class.name", "Toán 6A", "row_count", 3),
                List.of(Map.of("row.stt", 1, "row.student_name", "An", "row.present", 5L),
                        Map.of("row.stt", 2, "row.student_name", "Bình", "row.present", 7L),
                        Map.of("row.stt", 3, "row.student_name", "Chi", "row.present", 9L)));
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(filled))) {
            Sheet sheet = wb.getSheetAt(0);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Lớp: Toán 6A");
            assertThat(sheet.getRow(3).getCell(1).getStringCellValue()).isEqualTo("Bình");
            assertThat(sheet.getRow(4).getCell(2).getNumericCellValue()).isEqualTo(9);
            assertThat(sheet.getRow(4).getCell(3).getCellFormula()).isEqualTo("C5*2"); // formula follows the copied row
            assertThat(sheet.getRow(6).getCell(0).getStringCellValue()).isEqualTo("Tổng: 3"); // footer moved down
        }
    }

    /** Sample templates validate and export; unknown placeholders are reported as invalid. */
    @Test
    void sampleTemplateValidatesExportsAndUnknownPlaceholdersAreRejected() throws IOException {
        Long teacher = createTeacher("Giáo viên");
        ClassDetailResponse classroom = createClass(teacher, "Toán 8", FeeModel.PER_SESSION, 100_000, LocalDate.now().minusWeeks(2));
        createManagedStudent(teacher, "An", classroom.id());
        byte[] sample = templateService.sample(ReportTemplate.DataSource.CLASS_ROSTER).content();
        TemplateResponse valid = templateService.upload(teacher, "Danh sách", null, ReportTemplate.DataSource.CLASS_ROSTER, "ds.xlsx", sample);
        assertThat(valid.validationStatus()).isEqualTo(ReportTemplate.Validation.VALID);

        ExportResponse export = templateService.export(teacher, valid.id(), new ExportRequest(classroom.id(), null, null, null));
        assertThat(export.status()).isEqualTo(ReportExport.Status.SUCCEEDED);
        byte[] output = templateService.exportDownload(teacher, export.id()).content();
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(output))) {
            assertThat(wb.getSheetAt(0).getRow(4).getCell(1).getStringCellValue()).isEqualTo("An");
        }

        TemplateResponse invalid = templateService.upload(teacher, "Sai", null, ReportTemplate.DataSource.GRADES, "sai.xlsx",
                templateService.sample(ReportTemplate.DataSource.TUITION).content());
        assertThat(invalid.validationStatus()).isEqualTo(ReportTemplate.Validation.INVALID);
        assertThat(invalid.problems()).isNotEmpty();
    }

    /** A monthly report stays hidden from the student until it is published. */
    @Test
    void monthlyReportIsHiddenFromTheStudentUntilPublished() {
        Long teacher = createTeacher("Giáo viên");
        LocalDate monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(3);
        ClassDetailResponse classroom = createClass(teacher, "Toán 9", FeeModel.MONTHLY, 1, monday);
        Long[] student = createStudentAccount("Dung");
        // enrolled from the class start so the report month is covered even when the test runs on the 1st
        enrollAccount(teacher, student[1], classroom.id(), monday);
        Long enrollmentId = teacherStudentService.roster(teacher, classroom.id()).getFirst().enrollmentId();
        SessionResponse past = sessionService.classSessions(teacher, classroom.id()).stream()
                .filter(s -> s.endsAt().isBefore(Instant.now())).reduce((a, b) -> b).orElseThrow();
        sessionService.markAttendance(teacher, past.id(), new MarkAttendanceRequest(List.of(
                new AttendanceItem(enrollmentId, SessionAttendance.Status.PRESENT, null))));
        LocalDate month = past.startsAt().atZone(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).toLocalDate().withDayOfMonth(1);

        List<MonthlyReportSummary> reports = monthlyReportService.generate(teacher, classroom.id(), month);
        assertThat(reports).hasSize(1);
        assertThat(reports.getFirst().attendanceRate()).isEqualTo(100);
        assertThat(monthlyReportService.forStudent(student[0])).isEmpty();
        monthlyReportService.updateComment(teacher, reports.getFirst().id(), "Chăm chỉ");
        monthlyReportService.publish(teacher, List.of(reports.getFirst().id()));
        assertThat(monthlyReportService.forStudent(student[0])).extracting("teacherComment").containsExactly("Chăm chỉ");
    }

    /** A shared material is visible to students of the shared class only, and not to another teacher. */
    @Test
    void sharedMaterialIsVisibleToTheClassOnlyAndNotToAnotherTeacher() throws Exception {
        Long teacher = createTeacher("Giáo viên");
        Long other = createTeacher("Giáo viên khác");
        ClassDetailResponse classroom = createClass(teacher, "Văn 6", FeeModel.MONTHLY, 1, LocalDate.now());
        Long[] member = createStudentAccount("Thành viên");
        Long[] outsider = createStudentAccount("Người ngoài");
        enrollAccount(teacher, member[1], classroom.id());

        MaterialResponse material = materialService.upload(teacher, null, "Đề ôn tập chương 2", "Bài tập lớp 6 có đáp án",
                "de-on-tap.txt", "text/plain", "noi dung".getBytes(StandardCharsets.UTF_8));
        assertThat(materialService.storageUsage(teacher).usedBytes()).isEqualTo(8);
        assertThat(materialService.materials(teacher, null, true, null, "đáp án")).hasSize(1);
        assertThat(materialService.suggestTags(teacher, material.title(), "Bài tập lớp 6 có đáp án"))
                .contains("Ôn tập", "Bài tập", "Đáp án", "Lớp 6", "Chương 2");

        assertThat(materialService.forStudent(member[0])).isEmpty();
        materialService.share(teacher, material.id(), new ShareRequest(Set.of(classroom.id()), Set.of()));
        assertThat(materialService.forStudent(member[0])).extracting("title").containsExactly("Đề ôn tập chương 2");
        assertThat(materialService.forStudent(outsider[0])).isEmpty();

        mockMvc.perform(get("/api/v1/teacher/materials/{id}", material.id()).header("Authorization", bearer(other, UserRole.TEACHER)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/teacher/materials").param("all", "true").header("Authorization", bearer(other, UserRole.TEACHER)))
                .andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/v1/student/materials/{id}/file", material.id()).header("Authorization", bearer(outsider[0], UserRole.STUDENT)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/student/materials/{id}/file", material.id()).header("Authorization", bearer(member[0], UserRole.STUDENT)))
                .andExpect(status().isOk());

        materialService.delete(teacher, material.id());
        assertThat(materialService.storageUsage(teacher).usedBytes()).isZero();
    }
}
