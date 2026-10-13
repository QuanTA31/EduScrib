package org.example.be.service.dashboard;

import lombok.RequiredArgsConstructor;
import org.example.be.dto.classroom.ClassroomDtos.SessionResponse;
import org.example.be.entity.classroom.AbsenceRequest;
import org.example.be.entity.classroom.ClassSession;
import org.example.be.entity.classroom.ClassStatus;
import org.example.be.repository.classroom.AbsenceRequestRepository;
import org.example.be.repository.classroom.ClassroomRepository;
import org.example.be.service.classroom.SessionService;
import org.example.be.config.EduscribProperties;
import org.example.be.dto.dashboard.DashboardDtos.DashboardResponse;
import org.example.be.dto.dashboard.DashboardDtos.MonthlyRevenue;
import org.example.be.dto.finance.FinanceDtos.InvoiceResponse;
import org.example.be.entity.finance.TuitionInvoice;
import org.example.be.repository.finance.TuitionPaymentRepository;
import org.example.be.service.finance.InvoiceService;
import org.example.be.entity.portfolio.EnrollmentLead;
import org.example.be.repository.portfolio.EnrollmentLeadRepository;
import org.example.be.entity.user.TeacherStudentStatus;
import org.example.be.repository.user.TeacherStudentRepository;
import org.example.be.service.user.TeacherStudentService;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Read-only aggregate for the teacher home screen. */
@Service
@RequiredArgsConstructor
public class TeacherDashboardService {

    private final TeacherStudentRepository teacherStudentRepository;
    private final ClassroomRepository classroomRepository;
    private final TuitionPaymentRepository paymentRepository;
    private final EnrollmentLeadRepository leadRepository;
    private final AbsenceRequestRepository absenceRequestRepository;
    private final SessionService sessionService;
    private final InvoiceService invoiceService;
    private final TeacherStudentService teacherStudentService;
    private final JdbcClient jdbc;
    private final EduscribProperties properties;

    /**
     * Dashboard numbers of one teacher: active students, open classes, sessions this week and today, tuition received
     * this month, outstanding and overdue invoices, 30-day attendance rate, pending join requests, new leads and the
     * last 6 months of received vs invoiced tuition, plus pending absence requests.
     */
    @Transactional(readOnly = true)
    public DashboardResponse dashboard(Long teacherId) {
        ZoneId zone = properties.zoneId();
        LocalDate today = LocalDate.now(zone);
        LocalDate weekStart = today.minusDays(today.getDayOfWeek().getValue() - 1L);

        List<SessionResponse> week = sessionService.teacherSessions(teacherId,
                weekStart.atStartOfDay(zone).toInstant(), weekStart.plusDays(7).atStartOfDay(zone).toInstant());
        List<SessionResponse> todaySessions = week.stream()
                .filter(s -> s.startsAt().atZone(zone).toLocalDate().equals(today)).toList();
        int activeWeekSessions = (int) week.stream()
                .filter(s -> s.sessionStatus() != ClassSession.Status.CANCELLED).count();

        YearMonth thisMonth = YearMonth.now(zone);
        long received = receivedIn(teacherId, thisMonth, zone);

        List<InvoiceResponse> open = invoiceService.search(teacherId, null, null, null).stream()
                .filter(i -> i.remainingAmount() > 0 && i.status() != TuitionInvoice.Status.DRAFT)
                .toList();
        List<InvoiceResponse> overdue = open.stream().filter(InvoiceResponse::overdue)
                .sorted(Comparator.comparing(InvoiceResponse::dueDate)).toList();

        return new DashboardResponse(
                teacherStudentRepository.countByTeacherIdAndRelationshipStatus(teacherId, TeacherStudentStatus.ACTIVE),
                classroomRepository.countByTeacherIdAndClassStatusInAndDeletedAtIsNull(teacherId, List.of(ClassStatus.ACTIVE)),
                activeWeekSessions, received, open.stream().mapToLong(InvoiceResponse::remainingAmount).sum(), overdue.size(),
                attendanceRateLast30Days(teacherId),
                teacherStudentService.pendingJoinRequests(teacherId).size(),
                leadRepository.countByTeacherIdAndLeadStatus(teacherId, EnrollmentLead.Status.NEW),
                todaySessions, revenueLast6Months(teacherId, thisMonth, zone), overdue.stream().limit(5).toList(),
                absenceRequestRepository.countByTeacherIdAndRequestStatus(teacherId, AbsenceRequest.Status.PENDING));
    }

    /** Received vs invoiced (issued, by billing period start) tuition for the current and previous 5 months. */
    private List<MonthlyRevenue> revenueLast6Months(Long teacherId, YearMonth thisMonth, ZoneId zone) {
        List<MonthlyRevenue> revenue = new ArrayList<>();
        for (int i = 5; i >= 0; i--) {
            YearMonth month = thisMonth.minusMonths(i);
            long invoiced = jdbc.sql("""
                            select coalesce(sum(total_amount), 0) from finance.tuition_invoices
                            where teacher_id = ? and invoice_status not in ('DRAFT', 'VOID')
                              and billing_period_start >= ? and billing_period_start < ?
                            """)
                    .params(teacherId, month.atDay(1), month.plusMonths(1).atDay(1)).query(Long.class).single();
            revenue.add(new MonthlyRevenue(month.toString(), receivedIn(teacherId, month, zone), invoiced));
        }
        return revenue;
    }

    /** Sum of non-voided payments received during the month. */
    private long receivedIn(Long teacherId, YearMonth month, ZoneId zone) {
        return paymentRepository.sumReceived(teacherId, month.atDay(1).atStartOfDay(zone).toInstant(),
                month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant());
    }

    /** Share of attendance marks that are PRESENT or LATE over the last 30 days, as a percentage with one decimal. */
    private double attendanceRateLast30Days(Long teacherId) {
        Double rate = jdbc.sql("""
                        select avg(case when a.attendance_status in ('PRESENT', 'LATE') then 1.0 else 0.0 end)
                        from classroom.session_attendances a
                        join classroom.class_sessions s on s.id = a.session_id
                        where a.teacher_id = ? and s.starts_at >= now() - interval '30 days'
                        """)
                .param(teacherId).query(Double.class).optional().orElse(null);
        return rate == null ? 0 : Math.round(rate * 1000) / 10.0;
    }
}
