package org.example.be.controller.dashboard;

import lombok.RequiredArgsConstructor;
import org.example.be.dto.PageResponse;
import org.example.be.dto.audit.AuditDtos.TeacherAuditLogResponse;
import org.example.be.service.audit.AuditLogQueryService;
import org.example.be.auth.security.AuthenticatedUser;
import org.example.be.dto.dashboard.DashboardDtos.DashboardResponse;
import org.example.be.service.dashboard.TeacherDashboardService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read-only aggregates for the teacher: home screen and the change history of their own data. */
@RestController
@RequiredArgsConstructor
public class TeacherDashboardController {

    private final TeacherDashboardService dashboardService;
    private final AuditLogQueryService auditLogQueryService;

    /** GET /api/v1/teacher/dashboard — teacher only; numbers, today's sessions, revenue chart and overdue invoices. */
    @GetMapping("/api/v1/teacher/dashboard")
    public DashboardResponse dashboard() {
        return dashboardService.dashboard(AuthenticatedUser.currentUserId());
    }

    /**
     * GET /api/v1/teacher/audit-logs — teacher only; history of changes to the teacher's own money, attendance, grades
     * and students (category ATTENDANCE / GRADE / TUITION / STUDENT / ACCOUNT, optional class). Never other tenants.
     */
    @GetMapping("/api/v1/teacher/audit-logs")
    public PageResponse<TeacherAuditLogResponse> auditLogs(@RequestParam(required = false) String category,
                                                           @RequestParam(required = false) Long classId,
                                                           @RequestParam(defaultValue = "0") int page,
                                                           @RequestParam(defaultValue = "30") int size) {
        return auditLogQueryService.teacherLogs(AuthenticatedUser.currentUserId(), category, classId, page, size);
    }
}
