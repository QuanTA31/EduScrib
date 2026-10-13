package org.example.be.controller.administration;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.be.dto.administration.AdminDtos.FeedbackResponse;
import org.example.be.dto.administration.AdminDtos.SubmitFeedbackRequest;
import org.example.be.service.administration.FeedbackService;
import org.example.be.service.administration.FeedbackService.Screenshot;
import org.example.be.exception.ApiException;
import org.example.be.auth.security.AuthenticatedUser;
import org.example.be.util.Downloads;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

import java.util.List;

/** Feedback from logged-in teachers and students only. */
@RestController
@RequestMapping("/api/v1/feedback")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('TEACHER', 'STUDENT')")
public class FeedbackController {

    private final FeedbackService feedbackService;

    /** POST /api/v1/feedback — signed-in teacher or student; submits feedback (daily limit applies). */
    @PostMapping
    public FeedbackResponse submit(@Valid @RequestBody SubmitFeedbackRequest request,
                                   @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
        return feedbackService.submit(AuthenticatedUser.currentUserId(), request, userAgent);
    }

    /**
     * POST /api/v1/feedback/{feedbackId}/screenshots — the submitter only; attaches a PNG/JPG/WebP screenshot (≤ 5 MB,
     * at most 3). Returns the file id. 404 for someone else's feedback.
     */
    @PostMapping(value = "/{feedbackId}/screenshots", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Long attachScreenshot(@PathVariable Long feedbackId, @RequestPart("file") MultipartFile file) {
        try {
            return feedbackService.attachScreenshot(AuthenticatedUser.currentUserId(), feedbackId, file.getOriginalFilename(),
                    file.getContentType(), file.getBytes());
        } catch (IOException e) {
            throw ApiException.badRequest("Không đọc được ảnh tải lên");
        }
    }

    /** GET /api/v1/feedback/{feedbackId}/screenshots/{fileId} — the submitter only; one attached screenshot. */
    @GetMapping("/{feedbackId}/screenshots/{fileId}")
    public ResponseEntity<byte[]> screenshot(@PathVariable Long feedbackId, @PathVariable Long fileId) {
        Screenshot shot = feedbackService.screenshot(AuthenticatedUser.currentUserId(), feedbackId, fileId);
        return Downloads.inline(shot.content(), MediaType.parseMediaType(shot.contentType()), shot.fileName());
    }

    /** GET /api/v1/feedback/mine — signed-in user; own feedback with admin replies. */
    @GetMapping("/mine")
    public List<FeedbackResponse> mine() {
        return feedbackService.mine(AuthenticatedUser.currentUserId());
    }
}
