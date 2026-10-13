package org.example.be;

import org.example.be.auth.entity.UserRole;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.entity.finance.FeeModel;
import org.example.be.dto.reporting.ReportingDtos.ExportRequest;
import org.example.be.dto.reporting.ReportingDtos.TemplateResponse;
import org.example.be.entity.reporting.ReportTemplate;
import org.example.be.service.reporting.ExcelTemplateEngine.SheetGrid;
import org.example.be.service.reporting.ReportTemplateService;
import org.example.be.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Report preview: fills the template without storing a file, and only for the owner of the template. */
class ReportPreviewTest extends IntegrationTest {

    @Autowired
    private ReportTemplateService templateService;

    /** The preview shows the student rows of the class and creates no export; another teacher gets 404. */
    @Test
    void previewShowsFilledRowsAndIsTenantIsolated() throws Exception {
        Long teacher = createTeacher("Cô Xem Trước");
        ClassDetailResponse classroom = createClass(teacher, "Lớp xem trước", FeeModel.PER_SESSION, 100_000, LocalDate.now().minusDays(7));
        createManagedStudent(teacher, "Học viên Một", classroom.id());
        TemplateResponse template = templateService.upload(teacher, "Danh sách", null, ReportTemplate.DataSource.CLASS_ROSTER, "ds.xlsx",
                templateService.sample(ReportTemplate.DataSource.CLASS_ROSTER).content());

        List<SheetGrid> sheets = templateService.preview(teacher, template.id(), new ExportRequest(classroom.id(), null, null, null));
        assertThat(sheets).isNotEmpty();
        assertThat(sheets.getFirst().rows()).anySatisfy(row -> assertThat(row).contains("Học viên Một"));
        assertThat(templateService.exports(teacher)).isEmpty();

        Long other = createTeacher("Thầy Khác");
        mockMvc.perform(post("/api/v1/teacher/report-templates/{id}/preview", template.id())
                        .header("Authorization", bearer(other, UserRole.TEACHER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"classId\":" + classroom.id() + "}"))
                .andExpect(status().isNotFound());
    }
}
