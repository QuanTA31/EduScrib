package org.example.be.controller.portal;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.be.dto.classroom.ClassroomDtos.AbsenceRequestCreate;
import org.example.be.dto.classroom.ClassroomDtos.AbsenceRequestResponse;
import org.example.be.service.classroom.AbsenceRequestService;
import org.example.be.config.EduscribProperties;
import org.example.be.auth.security.AuthenticatedUser;
import org.example.be.util.Downloads;
import org.example.be.dto.finance.FinanceDtos.InvoiceResponse;
import org.example.be.service.finance.InvoicePdfService;
import org.example.be.service.finance.InvoiceService;
import org.example.be.dto.grading.GradingDtos.StudentGradesResponse;
import org.example.be.service.grading.GradebookService;
import org.example.be.dto.portal.PortalDtos.ClaimProfileRequest;
import org.example.be.dto.portal.PortalDtos.JoinClassRequest;
import org.example.be.dto.portal.PortalDtos.MyJoinRequestResponse;
import org.example.be.dto.portal.PortalDtos.ProfileResponse;
import org.example.be.dto.portal.PortalDtos.StudentAttendanceResponse;
import org.example.be.dto.portal.PortalDtos.StudentClassResponse;
import org.example.be.dto.portal.PortalDtos.StudentOverviewResponse;
import org.example.be.dto.portal.PortalDtos.StudentPackageResponse;
import org.example.be.dto.portal.PortalDtos.StudentSessionResponse;
import org.example.be.dto.portal.PortalDtos.StudentTuitionSummaryResponse;
import org.example.be.dto.portal.PortalDtos.UpdateProfileRequest;
import org.example.be.service.portal.StudentPortalService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/student")
@RequiredArgsConstructor
public class StudentPortalController {

    private final StudentPortalService portalService;
    private final AbsenceRequestService absenceRequestService;
    private final GradebookService gradebookService;
    private final InvoiceService invoiceService;
    private final InvoicePdfService pdfService;
    private final EduscribProperties properties;

    /**
     * GET /api/v1/student/overview — student only; dashboard numbers (classes, unpaid tuition, attendance) and upcoming
     * sessions.
     */
    @GetMapping("/overview")
    public StudentOverviewResponse overview() {
        return portalService.overview(userId());
    }

    /** GET /api/v1/student/classes — student only; current classes across all teachers with weekly slots. */
    @GetMapping("/classes")
    public List<StudentClassResponse> classes() {
        return portalService.classes(userId());
    }

    /** GET /api/v1/student/sessions — student only; sessions between two dates (inclusive) with own attendance. */
    @GetMapping("/sessions")
    public List<StudentSessionResponse> sessions(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                 @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return portalService.sessions(userId(), from.atStartOfDay(properties.zoneId()).toInstant(),
                to.plusDays(1).atStartOfDay(properties.zoneId()).toInstant());
    }

    /** GET /api/v1/student/grades — student only; published grade components and final grades per class. */
    @GetMapping("/grades")
    public List<StudentGradesResponse> grades() {
        return gradebookService.forStudent(portalService.requireStudent(userId()).getId());
    }

    /** GET /api/v1/student/packages — student only; prepaid session balances. */
    @GetMapping("/packages")
    public List<StudentPackageResponse> packages() {
        return portalService.packages(userId());
    }

    /**
     * GET /api/v1/student/invoices/{invoiceId}/pdf — student only; own invoice PDF, or a receipt when paymentId is
     * given.
     */
    @GetMapping("/invoices/{invoiceId}/pdf")
    public ResponseEntity<byte[]> invoicePdf(@PathVariable Long invoiceId,
                                             @RequestParam(required = false) Long paymentId) {
        InvoiceResponse invoice = invoiceService.forStudent(portalService.requireStudent(userId()).getId(), invoiceId);
        String name = paymentId == null ? invoice.invoiceNumber() + ".pdf" : "phieu-thu-" + paymentId + ".pdf";
        return Downloads.inline(pdfService.render(invoice, paymentId), MediaType.APPLICATION_PDF, name);
    }

    /** GET /api/v1/student/invoices — student only; issued invoices from all teachers. */
    @GetMapping("/invoices")
    public List<InvoiceResponse> invoices() {
        return portalService.invoices(userId());
    }

    /** POST /api/v1/student/join-requests — student only; asks to join a class with its join code. */
    @PostMapping("/join-requests")
    public MyJoinRequestResponse join(@Valid @RequestBody JoinClassRequest request) {
        return portalService.requestToJoin(userId(), request.joinCode());
    }

    /** GET /api/v1/student/join-requests — student only; own join requests and their status. */
    @GetMapping("/join-requests")
    public List<MyJoinRequestResponse> joinRequests() {
        return portalService.joinRequests(userId());
    }

    /**
     * POST /api/v1/student/claim-profile — student only; merges a teacher-managed profile into the account using a
     * claim code.
     */
    @PostMapping("/claim-profile")
    public ProfileResponse claim(@Valid @RequestBody ClaimProfileRequest request) {
        return portalService.claimProfile(userId(), request.code());
    }

    /** GET /api/v1/student/profile — student only; own profile and login info. */
    @GetMapping("/profile")
    public ProfileResponse profile() {
        return portalService.profile(userId());
    }

    /** PUT /api/v1/student/profile — student only; updates display name and guardian email. */
    @PutMapping("/profile")
    public ProfileResponse updateProfile(@Valid @RequestBody UpdateProfileRequest request) {
        return portalService.updateProfile(userId(), request);
    }

    /** GET /api/v1/student/attendance — student only; own attendance totals and history (optionally one class). */
    @GetMapping("/attendance")
    public StudentAttendanceResponse attendance(@RequestParam(required = false) Long classId) {
        return portalService.attendance(userId(), classId);
    }

    /** GET /api/v1/student/tuition/summary — student only; own billed / paid / remaining tuition across teachers. */
    @GetMapping("/tuition/summary")
    public StudentTuitionSummaryResponse tuitionSummary() {
        return portalService.tuitionSummary(userId());
    }

    /** POST /api/v1/student/sessions/{sessionId}/absence-requests — student only; asks to miss an upcoming session. */
    @PostMapping("/sessions/{sessionId}/absence-requests")
    public AbsenceRequestResponse requestAbsence(@PathVariable Long sessionId, @Valid @RequestBody AbsenceRequestCreate request) {
        return absenceRequestService.create(userId(), sessionId, request.reason());
    }

    /** GET /api/v1/student/absence-requests — student only; own absence requests, newest first. */
    @GetMapping("/absence-requests")
    public List<AbsenceRequestResponse> absenceRequests() {
        return absenceRequestService.mine(userId());
    }

    /** POST /api/v1/student/absence-requests/{requestId}/cancel — student only; withdraws an own pending request. */
    @PostMapping("/absence-requests/{requestId}/cancel")
    public AbsenceRequestResponse cancelAbsence(@PathVariable Long requestId) {
        return absenceRequestService.cancel(userId(), requestId);
    }

    /** Id of the signed-in user. */
    private static Long userId() {
        return AuthenticatedUser.currentUserId();
    }
}
