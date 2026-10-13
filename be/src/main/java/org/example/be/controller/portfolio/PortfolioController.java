package org.example.be.controller.portfolio;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.be.exception.ApiException;
import org.example.be.auth.security.AuthenticatedUser;
import org.example.be.entity.storage.StoredFile;
import org.example.be.util.Downloads;
import org.example.be.dto.portfolio.PortfolioDtos.ConvertLeadRequest;
import org.example.be.dto.portfolio.PortfolioDtos.ExperienceRequest;
import org.example.be.dto.portfolio.PortfolioDtos.ExperienceResponse;
import org.example.be.dto.portfolio.PortfolioDtos.LeadRequest;
import org.example.be.dto.portfolio.PortfolioDtos.LeadResponse;
import org.example.be.dto.portfolio.PortfolioDtos.LeadSummaryResponse;
import org.example.be.dto.portfolio.PortfolioDtos.PublicTeacherPage;
import org.example.be.dto.portfolio.PortfolioDtos.TeacherProfileRequest;
import org.example.be.dto.portfolio.PortfolioDtos.TeacherProfileResponse;
import org.example.be.dto.portfolio.PortfolioDtos.UpdateLeadRequest;
import org.example.be.entity.portfolio.EnrollmentLead;
import org.example.be.service.portfolio.PortfolioService;
import org.example.be.service.portfolio.TeacherPageService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

@RestController
@RequiredArgsConstructor
public class PortfolioController {

    private final PortfolioService portfolioService;
    private final TeacherPageService pageService;

    /**
     * GET /api/v1/public/teachers/{slug} — public; teacher portfolio page with open classes (only when the profile is
     * public).
     */
    @GetMapping("/api/v1/public/teachers/{slug}")
    public PublicTeacherPage publicPage(@PathVariable String slug) {
        return portfolioService.publicPage(slug);
    }

    /** GET /api/v1/public/teachers/{slug}/{image} — public; avatar or cover image of a public page (404 otherwise). */
    @GetMapping("/api/v1/public/teachers/{slug}/{image:avatar|cover}")
    public ResponseEntity<byte[]> publicImage(@PathVariable String slug, @PathVariable String image) {
        return image(pageService.publicImage(slug, purpose(image)));
    }

    /** POST /api/v1/public/teachers/{slug}/leads — public; sends an enrollment enquiry to the teacher. */
    @PostMapping("/api/v1/public/teachers/{slug}/leads")
    public void submitLead(@PathVariable String slug, @Valid @RequestBody LeadRequest request) {
        portfolioService.submitLead(slug, request);
    }

    /** GET /api/v1/teacher/leads — teacher only; enrollment enquiries, newest first, filtered by class, status and keyword. */
    @GetMapping("/api/v1/teacher/leads")
    public List<LeadResponse> leads(@RequestParam(required = false) Long classId,
                                    @RequestParam(required = false) EnrollmentLead.Status status,
                                    @RequestParam(required = false) String q) {
        return portfolioService.leads(teacherId(), classId, status, q);
    }

    /** GET /api/v1/teacher/leads/summary — teacher only; counts per status, last 7 days and conversion rate. */
    @GetMapping("/api/v1/teacher/leads/summary")
    public LeadSummaryResponse leadSummary() {
        return portfolioService.leadSummary(teacherId());
    }

    /** GET /api/v1/teacher/leads/export — teacher only; the (filtered) enquiries as Excel. */
    @GetMapping("/api/v1/teacher/leads/export")
    public ResponseEntity<byte[]> exportLeads(@RequestParam(required = false) Long classId,
                                              @RequestParam(required = false) EnrollmentLead.Status status,
                                              @RequestParam(required = false) String q) {
        return Downloads.attachment(portfolioService.exportLeads(teacherId(), classId, status, q), Downloads.XLSX,
                "dang-ky-hoc.xlsx");
    }

    /** PUT /api/v1/teacher/leads/{leadId} — teacher only; updates enquiry status and note. */
    @PutMapping("/api/v1/teacher/leads/{leadId}")
    public void updateLead(@PathVariable Long leadId, @Valid @RequestBody UpdateLeadRequest request) {
        portfolioService.updateLead(teacherId(), leadId, request);
    }

    /**
     * POST /api/v1/teacher/leads/{leadId}/convert — teacher only; creates a student profile from the enquiry (and
     * enrolls it in a class) — "Thêm thành học viên".
     */
    @PostMapping("/api/v1/teacher/leads/{leadId}/convert")
    public LeadResponse convertLead(@PathVariable Long leadId, @Valid @RequestBody ConvertLeadRequest request) {
        return portfolioService.convertLead(teacherId(), leadId, request);
    }

    /** GET /api/v1/teacher/profile — teacher only; own profile and portfolio settings. */
    @GetMapping("/api/v1/teacher/profile")
    public TeacherProfileResponse profile() {
        return portfolioService.profile(teacherId());
    }

    /** PUT /api/v1/teacher/profile — teacher only; updates profile and portfolio settings (slug must be unique). */
    @PutMapping("/api/v1/teacher/profile")
    public TeacherProfileResponse updateProfile(@Valid @RequestBody TeacherProfileRequest request) {
        return portfolioService.updateProfile(teacherId(), request);
    }

    /** GET /api/v1/teacher/profile/{image} — teacher only; own avatar or cover image (404 when not set). */
    @GetMapping("/api/v1/teacher/profile/{image:avatar|cover}")
    public ResponseEntity<byte[]> ownImage(@PathVariable String image) {
        return image(pageService.teacherImage(teacherId(), purpose(image)));
    }

    /** POST /api/v1/teacher/profile/{image} — teacher only; uploads a new avatar or cover (image ≤ 5 MB). */
    @PostMapping(value = "/api/v1/teacher/profile/{image:avatar|cover}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public TeacherProfileResponse uploadImage(@PathVariable String image, @RequestPart("file") MultipartFile file) throws IOException {
        pageService.uploadImage(teacherId(), purpose(image), file.getOriginalFilename(), file.getContentType(), file.getBytes());
        return portfolioService.profile(teacherId());
    }

    /** DELETE /api/v1/teacher/profile/{image} — teacher only; removes the avatar or cover. */
    @DeleteMapping("/api/v1/teacher/profile/{image:avatar|cover}")
    public TeacherProfileResponse deleteImage(@PathVariable String image) {
        pageService.deleteImage(teacherId(), purpose(image));
        return portfolioService.profile(teacherId());
    }

    /** GET /api/v1/teacher/profile/experiences — teacher only; degrees and experiences shown on the public page. */
    @GetMapping("/api/v1/teacher/profile/experiences")
    public List<ExperienceResponse> experiences() {
        return pageService.experiences(teacherId());
    }

    /** POST /api/v1/teacher/profile/experiences — teacher only; adds a degree or experience. */
    @PostMapping("/api/v1/teacher/profile/experiences")
    public ExperienceResponse createExperience(@Valid @RequestBody ExperienceRequest request) {
        return pageService.saveExperience(teacherId(), null, request);
    }

    /** PUT /api/v1/teacher/profile/experiences/{experienceId} — teacher only; edits an own entry (404 otherwise). */
    @PutMapping("/api/v1/teacher/profile/experiences/{experienceId}")
    public ExperienceResponse updateExperience(@PathVariable Long experienceId, @Valid @RequestBody ExperienceRequest request) {
        return pageService.saveExperience(teacherId(), experienceId, request);
    }

    /** DELETE /api/v1/teacher/profile/experiences/{experienceId} — teacher only; removes an own entry. */
    @DeleteMapping("/api/v1/teacher/profile/experiences/{experienceId}")
    public void deleteExperience(@PathVariable Long experienceId) {
        pageService.deleteExperience(teacherId(), experienceId);
    }

    /** Storage purpose for the "avatar" / "cover" path segment. */
    private static StoredFile.Purpose purpose(String image) {
        return "cover".equals(image.toLowerCase(Locale.ROOT)) ? StoredFile.Purpose.TEACHER_COVER : StoredFile.Purpose.TEACHER_AVATAR;
    }

    /** Serves an image inline (not cached); 404 when missing. */
    private ResponseEntity<byte[]> image(StoredFile file) {
        if (file == null) {
            throw ApiException.notFound("ảnh");
        }
        return Downloads.inline(pageService.read(file), MediaType.parseMediaType(file.getContentType()), file.getOriginalFileName());
    }

    /** Id of the signed-in teacher. */
    private static Long teacherId() {
        return AuthenticatedUser.currentUserId();
    }
}
