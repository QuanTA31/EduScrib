package org.example.be.dto.dashboard;

import org.example.be.dto.classroom.ClassroomDtos.SessionResponse;
import org.example.be.dto.finance.FinanceDtos.InvoiceResponse;

import java.util.List;

/** DTOs of the teacher dashboard. */
public final class DashboardDtos {

    /** Holder of nested DTO records; not instantiable. */
    private DashboardDtos() {
    }

    public record MonthlyRevenue(String month, long received, long invoiced) {
    }

    public record DashboardResponse(long activeStudents, long openClasses, int sessionsThisWeek,
                                    long receivedThisMonth, long outstandingAmount, int overdueInvoiceCount,
                                    double attendanceRateLast30Days, int pendingJoinRequests, long newLeads,
                                    List<SessionResponse> todaySessions, List<MonthlyRevenue> revenueLast6Months,
                                    List<InvoiceResponse> overdueInvoices, long pendingAbsenceRequests) {
    }
}
