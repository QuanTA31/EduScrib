package org.example.be.controller.user;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.be.auth.security.AuthenticatedUser;
import org.example.be.util.Downloads;
import org.springframework.http.ResponseEntity;
import org.example.be.dto.user.StudentDtos.ClaimInviteResponse;
import org.example.be.dto.user.StudentDtos.CreateStudentRequest;
import org.example.be.dto.user.StudentDtos.EnrollRequest;
import org.example.be.dto.user.StudentDtos.JoinRequestResponse;
import org.example.be.dto.user.StudentDtos.ReviewJoinRequest;
import org.example.be.dto.user.StudentDtos.RosterEntryResponse;
import org.example.be.dto.user.StudentDtos.StudentFilter;
import org.example.be.dto.user.StudentDtos.StudentResponse;
import org.example.be.dto.user.StudentDtos.StudentSummaryResponse;
import org.example.be.dto.user.StudentDtos.TemporaryPasswordResponse;
import org.example.be.dto.user.StudentDtos.UpdateStudentRequest;
import org.example.be.dto.user.StudentDtos.WithdrawRequest;
import org.example.be.service.user.TeacherStudentService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/teacher")
@RequiredArgsConstructor
public class TeacherStudentController {

    private final TeacherStudentService studentService;

    /**
     * GET /api/v1/teacher/students — teacher only; students with classes and metrics, optionally filtered by class,
     * academic group (GOOD, NEEDS_SUPPORT, ABSENT), tuition (UNPAID, OVERDUE, PAID) and keyword.
     */
    @GetMapping("/students")
    public List<StudentResponse> students(@RequestParam(required = false) Long classId,
                                          @RequestParam(required = false) String academic,
                                          @RequestParam(required = false) String tuition,
                                          @RequestParam(required = false) String q) {
        return studentService.listStudents(teacherId(), new StudentFilter(classId, academic, tuition, q));
    }

    /** GET /api/v1/teacher/students/summary — teacher only; counts for the top of the student screen. */
    @GetMapping("/students/summary")
    public StudentSummaryResponse summary() {
        return studentService.summary(teacherId());
    }

    /** GET /api/v1/teacher/students/export — teacher only; the (filtered) student list as Excel. */
    @GetMapping("/students/export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) Long classId,
                                         @RequestParam(required = false) String academic,
                                         @RequestParam(required = false) String tuition,
                                         @RequestParam(required = false) String q) {
        return Downloads.attachment(studentService.exportExcel(teacherId(), new StudentFilter(classId, academic, tuition, q)),
                Downloads.XLSX, "hoc-vien.xlsx");
    }

    /** GET /api/v1/teacher/students/{studentId} — teacher only; 404 if the student is not linked to the caller. */
    @GetMapping("/students/{studentId}")
    public StudentResponse student(@PathVariable Long studentId) {
        return studentService.getStudent(teacherId(), studentId);
    }

    /** POST /api/v1/teacher/students — teacher only; creates a managed profile or a username account for a student. */
    @PostMapping("/students")
    public StudentResponse createStudent(@Valid @RequestBody CreateStudentRequest request) {
        return studentService.createStudent(teacherId(), request);
    }

    /**
     * PUT /api/v1/teacher/students/{studentId} — teacher only; updates relationship fields (and profile fields for
     * profiles the teacher created).
     */
    @PutMapping("/students/{studentId}")
    public StudentResponse updateStudent(@PathVariable Long studentId, @Valid @RequestBody UpdateStudentRequest request) {
        return studentService.updateStudent(teacherId(), studentId, request);
    }

    /**
     * POST /api/v1/teacher/students/{studentId}/reset-password — teacher only; issues a temporary password for a
     * username student.
     */
    @PostMapping("/students/{studentId}/reset-password")
    public TemporaryPasswordResponse resetPassword(@PathVariable Long studentId) {
        return studentService.resetStudentPassword(teacherId(), studentId);
    }

    /** Merges the (account-less) student {studentId} into {targetStudentId}; returns the kept profile. */
    @PostMapping("/students/{studentId}/merge-into/{targetStudentId}")
    public StudentResponse merge(@PathVariable Long studentId, @PathVariable Long targetStudentId) {
        return studentService.mergeStudents(teacherId(), studentId, targetStudentId);
    }

    /**
     * POST /api/v1/teacher/students/{studentId}/claim-invite — teacher only; creates a code that lets a student claim a
     * managed profile.
     */
    @PostMapping("/students/{studentId}/claim-invite")
    public ClaimInviteResponse claimInvite(@PathVariable Long studentId) {
        return studentService.createClaimInvite(teacherId(), studentId);
    }

    /** GET /api/v1/teacher/classes/{classId}/roster — teacher only; enrollments of a class with attendance counts. */
    @GetMapping("/classes/{classId}/roster")
    public List<RosterEntryResponse> roster(@PathVariable Long classId) {
        return studentService.roster(teacherId(), classId);
    }

    /**
     * POST /api/v1/teacher/classes/{classId}/enrollments — teacher only; enrolls one of the teacher's students into the
     * class.
     */
    @PostMapping("/classes/{classId}/enrollments")
    public RosterEntryResponse enroll(@PathVariable Long classId, @Valid @RequestBody EnrollRequest request) {
        return studentService.enroll(teacherId(), classId, request);
    }

    /**
     * POST /api/v1/teacher/enrollments/{enrollmentId}/withdraw — teacher only; removes the student from the class as
     * of the optional body {@code leftOn} (missing = today; 400 when in the future or before the enrollment date),
     * keeping history; 404 if the enrollment belongs to another teacher.
     */
    @PostMapping("/enrollments/{enrollmentId}/withdraw")
    public void withdraw(@PathVariable Long enrollmentId, @RequestBody(required = false) WithdrawRequest request) {
        studentService.withdraw(teacherId(), enrollmentId, request == null ? null : request.leftOn());
    }

    /** POST /api/v1/teacher/enrollments/{enrollmentId}/pause — teacher only; pauses or resumes an enrollment. */
    @PostMapping("/enrollments/{enrollmentId}/pause")
    public void pause(@PathVariable Long enrollmentId, @RequestParam boolean paused) {
        studentService.setEnrollmentPaused(teacherId(), enrollmentId, paused);
    }

    /** GET /api/v1/teacher/join-requests — teacher only; pending join-code requests for all the teacher's classes. */
    @GetMapping("/join-requests")
    public List<JoinRequestResponse> joinRequests() {
        return studentService.pendingJoinRequests(teacherId());
    }

    /**
     * POST /api/v1/teacher/join-requests/{requestId}/review — teacher only; approves (enrolls) or rejects a join
     * request.
     */
    @PostMapping("/join-requests/{requestId}/review")
    public void review(@PathVariable Long requestId, @Valid @RequestBody ReviewJoinRequest request) {
        studentService.reviewJoinRequest(teacherId(), requestId, request);
    }

    /** Id of the signed-in teacher. */
    private static Long teacherId() {
        return AuthenticatedUser.currentUserId();
    }
}
