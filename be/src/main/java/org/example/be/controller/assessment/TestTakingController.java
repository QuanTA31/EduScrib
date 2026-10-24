package org.example.be.controller.assessment;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.be.dto.assessment.AssessmentDtos.AttemptResultResponse;
import org.example.be.dto.assessment.AssessmentDtos.AttemptSessionResponse;
import org.example.be.dto.assessment.AssessmentDtos.SaveAnswerRequest;
import org.example.be.dto.assessment.AssessmentDtos.StartByLinkRequest;
import org.example.be.dto.assessment.AssessmentDtos.StudentTestResponse;
import org.example.be.dto.assessment.AssessmentDtos.TestEntryResponse;
import org.example.be.service.assessment.TestTakingService;
import org.example.be.auth.security.AuthenticatedUser;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Public test-taking endpoints (secured by the link token + passcode, then by the attempt token) and the
 * logged-in student's entry points.
 */
@RestController
@RequiredArgsConstructor
public class TestTakingController {

    private final TestTakingService takingService;

    /** GET /api/v1/public/tests/{linkToken} — public; test info shown before entering the passcode and name. */
    @GetMapping("/api/v1/public/tests/{linkToken}")
    public TestEntryResponse entry(@PathVariable String linkToken) {
        return takingService.entry(linkToken);
    }

    /**
     * POST /api/v1/public/tests/{linkToken}/start — public; starts an attempt with passcode + name (wrong passcodes are
     * throttled per link and client address: 429 without comparing the code once the limit is hit).
     */
    @PostMapping("/api/v1/public/tests/{linkToken}/start")
    public AttemptSessionResponse startByLink(@PathVariable String linkToken, @Valid @RequestBody StartByLinkRequest request,
                                              HttpServletRequest http) {
        return takingService.startByLink(linkToken, request, http.getRemoteAddr());
    }

    /**
     * GET /api/v1/public/attempts/{attemptToken} — public with attempt token; questions (without answers) and saved
     * responses.
     */
    @GetMapping("/api/v1/public/attempts/{attemptToken}")
    public AttemptSessionResponse session(@PathVariable String attemptToken) {
        return takingService.session(attemptToken);
    }

    /** PUT /api/v1/public/attempts/{attemptToken}/answers — public with attempt token; autosaves one answer. */
    @PutMapping("/api/v1/public/attempts/{attemptToken}/answers")
    public void saveAnswer(@PathVariable String attemptToken, @Valid @RequestBody SaveAnswerRequest request) {
        takingService.saveAnswer(attemptToken, request);
    }

    /**
     * POST /api/v1/public/attempts/{attemptToken}/submit — public with attempt token; submits and auto-grades the
     * attempt.
     */
    @PostMapping("/api/v1/public/attempts/{attemptToken}/submit")
    public AttemptResultResponse submit(@PathVariable String attemptToken) {
        return takingService.submit(attemptToken);
    }

    /**
     * GET /api/v1/public/attempts/{attemptToken}/result — public with attempt token; result according to the test's
     * visibility setting.
     */
    @GetMapping("/api/v1/public/attempts/{attemptToken}/result")
    public AttemptResultResponse result(@PathVariable String attemptToken) {
        return takingService.result(attemptToken);
    }

    /** GET /api/v1/student/tests — student only; tests of the student's classes with attempt status and score. */
    @GetMapping("/api/v1/student/tests")
    public List<StudentTestResponse> studentTests() {
        return takingService.studentTests(AuthenticatedUser.currentUserId());
    }

    /** POST /api/v1/student/tests/{testId}/start — student only; starts or resumes an attempt on a class test. */
    @PostMapping("/api/v1/student/tests/{testId}/start")
    public AttemptSessionResponse startForStudent(@PathVariable Long testId) {
        return takingService.startForStudent(AuthenticatedUser.currentUserId(), testId);
    }

    /** GET /api/v1/student/test-attempts/{attemptId}/result — student only; result of the student's own attempt. */
    @GetMapping("/api/v1/student/test-attempts/{attemptId}/result")
    public AttemptResultResponse studentResult(@PathVariable Long attemptId) {
        return takingService.resultForStudent(AuthenticatedUser.currentUserId(), attemptId);
    }
}
