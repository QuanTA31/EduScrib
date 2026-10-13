package org.example.be;

import org.example.be.dto.assessment.AssessmentDtos.TestRequest;
import org.example.be.entity.assessment.Test;
import org.example.be.service.assessment.TestService;
import org.example.be.auth.entity.UserRole;
import org.example.be.dto.classroom.ClassroomDtos.AbsenceRequestResponse;
import org.example.be.dto.classroom.ClassroomDtos.ClassDetailResponse;
import org.example.be.dto.classroom.ClassroomDtos.SessionResponse;
import org.example.be.service.classroom.AbsenceRequestService;
import org.example.be.service.classroom.SessionService;
import org.example.be.exception.ApiException;
import org.example.be.entity.finance.FeeModel;
import org.example.be.dto.material.MaterialDtos.FolderRequest;
import org.example.be.service.material.MaterialService;
import org.example.be.dto.portfolio.PortfolioDtos.ExperienceRequest;
import org.example.be.dto.portfolio.PortfolioDtos.LeadRequest;
import org.example.be.dto.portfolio.PortfolioDtos.TeacherProfileRequest;
import org.example.be.service.portfolio.PortfolioService;
import org.example.be.service.portfolio.TeacherPageService;
import org.example.be.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.Instant;
import java.time.LocalDate;
import java.time.DayOfWeek;
import java.time.temporal.TemporalAdjusters;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Teacher B (and students) cannot reach teacher A's data through the endpoints added for the screens (V5). */
class ScreenFeaturesIsolationTest extends IntegrationTest {

    @Autowired
    private SessionService sessionService;
    @Autowired
    private AbsenceRequestService absenceRequestService;
    @Autowired
    private MaterialService materialService;
    @Autowired
    private PortfolioService portfolioService;
    @Autowired
    private TeacherPageService pageService;
    @Autowired
    private TestService testService;
    @Autowired
    private jakarta.persistence.EntityManager entityManager;

    private Long teacherA;
    private ClassDetailResponse classOfA;
    private ClassDetailResponse classOfB;
    private Long[] studentOfA;
    private String tokenB;

    /** Teacher A with a class, an account student and data of every new feature; teacher B with an own class. */
    @BeforeEach
    void setUp() {
        teacherA = createTeacher("Giáo viên A");
        Long teacherB = createTeacher("Giáo viên B");
        LocalDate start = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(2);
        classOfA = createClass(teacherA, "Lớp của A", FeeModel.MONTHLY, 100_000, start);
        classOfB = createClass(teacherB, "Lớp của B", FeeModel.MONTHLY, 100_000, start);
        studentOfA = createStudentAccount("Học viên của A");
        enrollAccount(teacherA, studentOfA[1], classOfA.id(), start);
        tokenB = bearer(teacherB, UserRole.TEACHER);
    }

    /** Attendance statistics, grade settings, grade book export / copy and tuition policy copy stay inside the tenant. */
    @org.junit.jupiter.api.Test
    void classScopedEndpointsReturn404ForAnotherTeacher() throws Exception {
        mockMvc.perform(get("/api/v1/teacher/attendance/summary").header("Authorization", tokenB)
                        .param("from", "2026-01-01").param("to", "2026-01-31").param("classId", classOfA.id().toString()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/teacher/classes/{id}/gradebook/export", classOfA.id()).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/v1/teacher/classes/{id}/grade-settings", classOfA.id()).header("Authorization", tokenB)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decimalPlaces\":1}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/teacher/classes/{id}/grade-components/copy-from/{source}", classOfB.id(), classOfA.id())
                        .header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/teacher/classes/{id}/tuition-policy/copy-from/{source}", classOfB.id(), classOfA.id())
                        .header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/teacher/invoices/summary").header("Authorization", tokenB)
                        .param("classId", classOfA.id().toString()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/teacher/attendance/alerts").header("Authorization", tokenB))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/v1/teacher/students").header("Authorization", tokenB).param("q", "Học viên của A"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/v1/teacher/students/summary").header("Authorization", tokenB))
                .andExpect(status().isOk()).andExpect(jsonPath("$.activeStudents").value(0));
    }

    /** Requests shaped like the current front end (without the V5 fields) are still accepted. */
    @org.junit.jupiter.api.Test
    void requestsWithoutTheNewFieldsStillWork() throws Exception {
        String tokenA = bearer(teacherA, UserRole.TEACHER);
        mockMvc.perform(post("/api/v1/teacher/tests").header("Authorization", tokenA).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Bài cũ\",\"classId\":" + classOfA.id()
                                + ",\"requiresLogin\":false,\"maxAttemptsPerTaker\":1,\"resultVisibility\":\"SCORE_ONLY\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shuffleQuestions").value(false))
                .andExpect(jsonPath("$.summary.classIds[0]").value(classOfA.id()));
        mockMvc.perform(post("/api/v1/teacher/classes/{id}/grade-components", classOfA.id()).header("Authorization", tokenA)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"componentName\":\"Miệng\",\"weightPercent\":10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceType").value("MANUAL"))
                .andExpect(jsonPath("$.dropLowest").value(false));
        String slug = portfolioService.profile(teacherA).publicSlug();
        mockMvc.perform(put("/api/v1/teacher/profile").header("Authorization", tokenA).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"fullName\":\"Giáo viên A\",\"publicSlug\":\"" + slug + "\",\"profilePublic\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.themeColor").value("INDIGO"));
        mockMvc.perform(post("/api/v1/teacher/students").header("Authorization", tokenA).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"displayName\":\"Học viên mới\",\"guardianConsentConfirmed\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.studentCode").exists());
    }

    /** Absence requests: another teacher cannot review them, another student cannot cancel them. */
    @org.junit.jupiter.api.Test
    void absenceRequestsStayWithTheirTeacherAndStudent() throws Exception {
        SessionResponse future = sessionService.classSessions(teacherA, classOfA.id()).stream()
                .filter(s -> s.startsAt().isAfter(Instant.now())).findFirst().orElseThrow();
        AbsenceRequestResponse request = absenceRequestService.create(studentOfA[0], future.id(), "Bận việc nhà");
        mockMvc.perform(post("/api/v1/teacher/absence-requests/{id}/review", request.id()).header("Authorization", tokenB)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"approve\":true}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/teacher/absence-requests").header("Authorization", tokenB))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        Long[] stranger = createStudentAccount("Người lạ");
        String strangerToken = bearer(stranger[0], UserRole.STUDENT);
        mockMvc.perform(post("/api/v1/student/absence-requests/{id}/cancel", request.id()).header("Authorization", strangerToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/student/sessions/{id}/absence-requests", future.id()).header("Authorization", strangerToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Không phải lớp mình\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/student/absence-requests").header("Authorization", strangerToken))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/v1/teacher/attendance/alerts").header("Authorization", strangerToken))
                .andExpect(status().isForbidden());
        assertThatThrownBy(() -> absenceRequestService.review(teacherA + 1_000_000, request.id(), true, null))
                .isInstanceOf(ApiException.class);
    }

    /** Material zip, test attempt export, leads and experiences of teacher A are 404 for teacher B. */
    @org.junit.jupiter.api.Test
    void materialsTestsLeadsAndExperiencesReturn404ForAnotherTeacher() throws Exception {
        Long folder = materialService.saveFolder(teacherA, null, new FolderRequest("Thư mục A", null)).id();
        mockMvc.perform(get("/api/v1/teacher/material-folders/{id}/zip", folder).header("Authorization", tokenB))
                .andExpect(status().isNotFound());

        Long testId = testService.saveTest(teacherA, null, new TestRequest("Bài của A", null, classOfA.id(), 15, null, null,
                false, 1, Test.ResultVisibility.SCORE_ONLY)).summary().id();
        mockMvc.perform(get("/api/v1/teacher/tests/{id}/attempts/export", testId).header("Authorization", tokenB))
                .andExpect(status().isNotFound());
        mockMvc.perform(put("/api/v1/teacher/tests/{id}", testId).header("Authorization", tokenB)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Đổi\",\"requiresLogin\":false,\"maxAttemptsPerTaker\":1,\"resultVisibility\":\"AFTER_CLOSE\",\"classIds\":["
                                + classOfA.id() + "]}"))
                .andExpect(status().isNotFound());

        String slug = portfolioService.profile(teacherA).publicSlug();
        portfolioService.updateProfile(teacherA, new TeacherProfileRequest("Giáo viên A", null, slug, null, null, true));
        entityManager.flush(); // the public page is read through a database view
        portfolioService.submitLead(slug, new LeadRequest("Phụ huynh", null, "0912000111", null, null, null));
        Long leadId = portfolioService.leads(teacherA).getFirst().id();
        mockMvc.perform(post("/api/v1/teacher/leads/{id}/convert", leadId).header("Authorization", tokenB)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/teacher/leads/summary").header("Authorization", tokenB))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(0));

        Long experience = pageService.saveExperience(teacherA, null, new ExperienceRequest("Cử nhân", null, null, null, null, null)).id();
        mockMvc.perform(put("/api/v1/teacher/profile/experiences/{id}", experience).header("Authorization", tokenB)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"Bị sửa\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/teacher/profile/avatar").header("Authorization", tokenB))
                .andExpect(status().isNotFound());
    }
}
