package org.example.be.service.portfolio;

import lombok.RequiredArgsConstructor;
import org.example.be.auth.repository.UserRepository;
import org.example.be.entity.classroom.Classroom;
import org.example.be.repository.classroom.ClassroomRepository;
import org.example.be.config.EduscribProperties;
import org.example.be.util.ExcelKit;
import org.example.be.exception.ApiException;
import org.example.be.service.notification.NotificationService;
import org.example.be.dto.portfolio.PortfolioDtos.ConvertLeadRequest;
import org.example.be.dto.portfolio.PortfolioDtos.LeadRequest;
import org.example.be.dto.portfolio.PortfolioDtos.LeadResponse;
import org.example.be.dto.portfolio.PortfolioDtos.LeadSummaryResponse;
import org.example.be.dto.portfolio.PortfolioDtos.PublicClass;
import org.example.be.dto.portfolio.PortfolioDtos.PublicExperience;
import org.example.be.dto.portfolio.PortfolioDtos.PublicTeacherPage;
import org.example.be.dto.portfolio.PortfolioDtos.TeacherProfileRequest;
import org.example.be.dto.portfolio.PortfolioDtos.TeacherProfileResponse;
import org.example.be.dto.portfolio.PortfolioDtos.UpdateLeadRequest;
import org.example.be.entity.portfolio.EnrollmentLead;
import org.example.be.repository.portfolio.EnrollmentLeadRepository;
import org.example.be.dto.user.StudentDtos.CreateStudentRequest;
import org.example.be.entity.user.TeacherProfile;
import org.example.be.repository.user.TeacherProfileRepository;
import org.example.be.service.user.TeacherStudentService;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/** Public teacher page reads only the public_site views (no private columns can leak). */
@Service
@RequiredArgsConstructor
public class PortfolioService {

    private final JdbcClient jdbc;
    private final EnrollmentLeadRepository leadRepository;
    private final TeacherProfileRepository teacherProfileRepository;
    private final ClassroomRepository classroomRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    private final TeacherStudentService teacherStudentService;
    private final EduscribProperties properties;

    /**
     * Public page data read from the public_site views (only public profiles and publicly listed classes); 404
     * otherwise.
     */
    @Transactional(readOnly = true)
    public PublicTeacherPage publicPage(String slug) {
        Map<String, Object> profile = jdbc.sql("""
                        select teacher_id, public_slug, full_name, headline, biography, honorific, slogan,
                               years_of_experience, facebook_url, youtube_url, website_url, theme_color, has_avatar, has_cover
                        from public_site.public_teacher_profiles_view where public_slug = ?
                        """)
                .param(slug).query().listOfRows().stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("trang giáo viên"));
        List<PublicExperience> experiences = jdbc.sql("""
                        select title, organization, start_year, end_year, description
                        from public_site.public_teacher_experiences_view where public_slug = ? order by display_order
                        """)
                .param(slug)
                .query((rs, i) -> new PublicExperience(rs.getString("title"), rs.getString("organization"),
                        (Integer) rs.getObject("start_year", Integer.class), (Integer) rs.getObject("end_year", Integer.class),
                        rs.getString("description")))
                .list();
        List<PublicClass> classes = jdbc.sql("""
                        select class_id, class_name, subject_name, grade_level, public_description, start_date, capacity,
                               seats_remaining, fee_model, fee_amount, weekly_schedule::text as weekly_schedule
                        from public_site.public_teacher_open_classes_view where teacher_slug = ? order by class_name
                        """)
                .param(slug)
                .query((rs, i) -> new PublicClass(rs.getLong("class_id"), rs.getString("class_name"),
                        rs.getString("subject_name"), rs.getString("grade_level"), rs.getString("public_description"),
                        rs.getObject("start_date", java.time.LocalDate.class), (Integer) rs.getObject("capacity", Integer.class),
                        (Long) rs.getObject("seats_remaining", Long.class), rs.getString("fee_model"),
                        (Long) rs.getObject("fee_amount", Long.class), rs.getString("weekly_schedule")))
                .list();
        Object years = profile.get("years_of_experience");
        return new PublicTeacherPage((String) profile.get("public_slug"), (String) profile.get("full_name"),
                (String) profile.get("headline"), (String) profile.get("biography"), experiences, classes,
                (String) profile.get("honorific"), (String) profile.get("slogan"),
                years == null ? null : ((Number) years).intValue(), (String) profile.get("facebook_url"),
                (String) profile.get("youtube_url"), (String) profile.get("website_url"), (String) profile.get("theme_color"),
                Boolean.TRUE.equals(profile.get("has_avatar")), Boolean.TRUE.equals(profile.get("has_cover")));
    }

    /**
     * Saves an enquiry for a public teacher (phone or email required); the phone is normalised to digits with an
     * optional leading '+' (8-15 digits), and a class id is kept only when that class is publicly listed.
     * Notifies the teacher.
     */
    @Transactional
    public void submitLead(String slug, LeadRequest request) {
        String phone = normalizePhone(request.phoneNumber());
        if (phone != null && !phone.matches("^\\+?[0-9]{8,15}$")) {
            throw ApiException.badRequest("Số điện thoại không hợp lệ");
        }
        if (phone == null && !StringUtils.hasText(request.email())) {
            throw ApiException.badRequest("Vui lòng để lại số điện thoại hoặc email");
        }
        Long teacherId = jdbc.sql("select teacher_id from public_site.public_teacher_profiles_view where public_slug = ?")
                .param(slug).query(Long.class).optional()
                .orElseThrow(() -> ApiException.notFound("trang giáo viên"));
        Long classId = null;
        if (request.classId() != null) {
            boolean listed = jdbc.sql("select count(*) from public_site.public_teacher_open_classes_view where class_id = ? and teacher_slug = ?")
                    .params(request.classId(), slug).query(Long.class).single() > 0;
            classId = listed ? request.classId() : null;
        }
        EnrollmentLead lead = new EnrollmentLead();
        lead.setTeacherId(teacherId);
        lead.setClassId(classId);
        lead.setContactName(request.contactName().trim());
        lead.setStudentName(StringUtils.hasText(request.studentName()) ? request.studentName().trim() : null);
        lead.setPhoneNumber(phone);
        lead.setEmail(StringUtils.hasText(request.email()) ? request.email().trim().toLowerCase(Locale.ROOT) : null);
        lead.setMessage(request.message());
        leadRepository.save(lead);
        notificationService.notify(teacherId, "LEAD_RECEIVED", "Đăng ký học mới từ " + lead.getContactName(),
                request.message(), "/app/leads");
    }

    /**
     * Strips separators from a phone number, keeping digits and a leading '+'.
     *
     * @return the cleaned number, or null when blank or nothing is left
     */
    private static String normalizePhone(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String trimmed = raw.replaceAll("[\\s.()\\-]", "");
        String digits = trimmed.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) {
            return null;
        }
        return trimmed.startsWith("+") ? "+" + digits : digits;
    }

    /** Teacher's enquiries with class names. */
    @Transactional(readOnly = true)
    public List<LeadResponse> leads(Long teacherId) {
        return leads(teacherId, null, null, null);
    }

    /** Teacher's enquiries filtered by class, status and a keyword in names, phone or email. */
    @Transactional(readOnly = true)
    public List<LeadResponse> leads(Long teacherId, Long classId, EnrollmentLead.Status status, String keyword) {
        Map<Long, String> classNames = classroomRepository.findByTeacherIdAndDeletedAtIsNullOrderByCreatedAtDesc(teacherId)
                .stream().collect(Collectors.toMap(Classroom::getId, Classroom::getClassName));
        String q = StringUtils.hasText(keyword) ? keyword.trim().toLowerCase(Locale.ROOT) : null;
        return leadRepository.findByTeacherIdOrderByCreatedAtDesc(teacherId).stream()
                .filter(l -> classId == null || classId.equals(l.getClassId()))
                .filter(l -> status == null || status == l.getLeadStatus())
                .filter(l -> q == null || java.util.stream.Stream.of(l.getContactName(), l.getStudentName(), l.getPhoneNumber(), l.getEmail())
                        .anyMatch(v -> v != null && v.toLowerCase(Locale.ROOT).contains(q)))
                .map(l -> toLead(l, classNames)).toList();
    }

    /** Counts per status, enquiries of the last 7 days and the share converted into students. */
    @Transactional(readOnly = true)
    public LeadSummaryResponse leadSummary(Long teacherId) {
        List<EnrollmentLead> leads = leadRepository.findByTeacherIdOrderByCreatedAtDesc(teacherId);
        Instant weekAgo = Instant.now().minus(7, ChronoUnit.DAYS);
        long enrolled = leads.stream().filter(l -> l.getLeadStatus() == EnrollmentLead.Status.ENROLLED).count();
        return new LeadSummaryResponse(leads.size(),
                leads.stream().filter(l -> l.getLeadStatus() == EnrollmentLead.Status.NEW).count(),
                leads.stream().filter(l -> l.getLeadStatus() == EnrollmentLead.Status.CONTACTED).count(), enrolled,
                leads.stream().filter(l -> l.getLeadStatus() == EnrollmentLead.Status.DROPPED).count(),
                leads.stream().filter(l -> l.getCreatedAt().isAfter(weekAgo)).count(),
                leads.isEmpty() ? 0 : (int) Math.round(enrolled * 100.0 / leads.size()));
    }

    /** Excel of the (filtered) enquiries. */
    @Transactional(readOnly = true)
    public byte[] exportLeads(Long teacherId, Long classId, EnrollmentLead.Status status, String keyword) {
        DateTimeFormatter format = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(properties.zoneId());
        return ExcelKit.table("Đăng ký học", List.of(
                new ExcelKit.Column<LeadResponse>("Ngày gửi", 18, l -> format.format(l.createdAt())),
                new ExcelKit.Column<LeadResponse>("Người liên hệ", 24, LeadResponse::contactName),
                new ExcelKit.Column<LeadResponse>("Học viên", 24, LeadResponse::studentName),
                new ExcelKit.Column<LeadResponse>("Số điện thoại", 16, LeadResponse::phoneNumber),
                new ExcelKit.Column<LeadResponse>("Email", 26, LeadResponse::email),
                new ExcelKit.Column<LeadResponse>("Lớp quan tâm", 24, LeadResponse::className),
                new ExcelKit.Column<LeadResponse>("Lời nhắn", 40, LeadResponse::message),
                new ExcelKit.Column<LeadResponse>("Trạng thái", 16, l -> switch (l.status()) {
                    case NEW -> "Mới";
                    case CONTACTED -> "Đã liên hệ";
                    case ENROLLED -> "Đã nhận vào lớp";
                    case DROPPED -> "Từ chối";
                }),
                new ExcelKit.Column<LeadResponse>("Ghi chú", 30, LeadResponse::teacherNote)),
                leads(teacherId, classId, status, keyword));
    }

    /**
     * Creates a managed student profile from an enquiry (the student name, or the contact name when no student name was
     * given; the contact becomes the guardian), enrolls it in the class when given, and marks the enquiry ENROLLED.
     */
    @Transactional
    public LeadResponse convertLead(Long teacherId, Long leadId, ConvertLeadRequest request) {
        EnrollmentLead lead = leadRepository.findByIdAndTeacherId(leadId, teacherId)
                .orElseThrow(() -> ApiException.notFound("đăng ký học"));
        if (lead.getConvertedStudentId() != null) {
            throw ApiException.badRequest("Đăng ký này đã được thêm thành học viên");
        }
        String name = StringUtils.hasText(request.studentName()) ? request.studentName().trim()
                : StringUtils.hasText(lead.getStudentName()) ? lead.getStudentName().trim() : lead.getContactName().trim();
        boolean contactIsGuardian = StringUtils.hasText(lead.getStudentName()) || StringUtils.hasText(request.studentName());
        Long classId = request.classId() != null ? request.classId() : lead.getClassId();
        String note = "Từ đăng ký học ngày " + DateTimeFormatter.ofPattern("dd/MM/yyyy").withZone(properties.zoneId())
                .format(lead.getCreatedAt()) + (StringUtils.hasText(lead.getMessage()) ? ": " + lead.getMessage().trim() : "");
        Long studentId = teacherStudentService.createStudent(teacherId, new CreateStudentRequest(
                name.length() > 100 ? name.substring(0, 100) : name, null, lead.getEmail(), classId, false,
                note.length() > 2000 ? note.substring(0, 2000) : note,
                contactIsGuardian ? truncate(lead.getContactName(), 100) : null, lead.getPhoneNumber(), null)).id();
        lead.setConvertedStudentId(studentId);
        lead.setLeadStatus(EnrollmentLead.Status.ENROLLED);
        Map<Long, String> classNames = classroomRepository.findByTeacherIdAndDeletedAtIsNullOrderByCreatedAtDesc(teacherId)
                .stream().collect(Collectors.toMap(Classroom::getId, Classroom::getClassName));
        return toLead(lead, classNames);
    }

    /** Maps an enquiry to its DTO. */
    private static LeadResponse toLead(EnrollmentLead l, Map<Long, String> classNames) {
        return new LeadResponse(l.getId(), l.getClassId(), classNames.get(l.getClassId()), l.getContactName(),
                l.getStudentName(), l.getPhoneNumber(), l.getEmail(), l.getMessage(), l.getLeadStatus(),
                l.getTeacherNote(), l.getCreatedAt(), l.getConvertedStudentId());
    }

    /** Trimmed value cut to {@code max} characters; null stays null. */
    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        String clean = value.trim();
        return clean.length() > max ? clean.substring(0, max) : clean;
    }

    /** Changes the status and note of an enquiry owned by the teacher. */
    @Transactional
    public void updateLead(Long teacherId, Long leadId, UpdateLeadRequest request) {
        EnrollmentLead lead = leadRepository.findByIdAndTeacherId(leadId, teacherId)
                .orElseThrow(() -> ApiException.notFound("đăng ký học"));
        lead.setLeadStatus(request.status());
        lead.setTeacherNote(request.teacherNote());
    }

    /** Teacher profile with login email. */
    @Transactional(readOnly = true)
    public TeacherProfileResponse profile(Long teacherId) {
        TeacherProfile p = teacherProfileRepository.findById(teacherId).orElseThrow();
        String email = userRepository.findById(teacherId).map(u -> u.getEmail()).orElse(null);
        return new TeacherProfileResponse(p.getFullName(), p.getPhoneNumber(), p.getPublicSlug(), p.getHeadline(),
                p.getBiography(), p.isProfilePublic(), email, p.getHonorific(), p.getSlogan(),
                p.getYearsOfExperience() == null ? null : p.getYearsOfExperience().intValue(), p.getFacebookUrl(),
                p.getYoutubeUrl(), p.getWebsiteUrl(), p.getThemeColor(), p.getAvatarFileId() != null, p.getCoverFileId() != null);
    }

    /** Updates profile fields; the new slug must not be taken by another teacher. */
    @Transactional
    public TeacherProfileResponse updateProfile(Long teacherId, TeacherProfileRequest request) {
        TeacherProfile p = teacherProfileRepository.findById(teacherId).orElseThrow();
        if (!p.getPublicSlug().equals(request.publicSlug()) && teacherProfileRepository.existsByPublicSlug(request.publicSlug())) {
            throw ApiException.conflict("Đường dẫn trang cá nhân đã có người dùng");
        }
        p.setFullName(request.fullName().trim());
        p.setPhoneNumber(request.phoneNumber());
        p.setPublicSlug(request.publicSlug());
        p.setHeadline(request.headline());
        p.setBiography(request.biography());
        p.setProfilePublic(request.profilePublic());
        // portfolio extras: null keeps the current value, an empty string clears it
        if (request.honorific() != null) {
            p.setHonorific(StringUtils.hasText(request.honorific()) ? request.honorific().trim() : null);
        }
        if (request.slogan() != null) {
            p.setSlogan(StringUtils.hasText(request.slogan()) ? request.slogan().trim() : null);
        }
        if (request.yearsOfExperience() != null) {
            p.setYearsOfExperience(request.yearsOfExperience() == 0 ? null : request.yearsOfExperience().shortValue());
        }
        if (request.facebookUrl() != null) {
            p.setFacebookUrl(StringUtils.hasText(request.facebookUrl()) ? request.facebookUrl().trim() : null);
        }
        if (request.youtubeUrl() != null) {
            p.setYoutubeUrl(StringUtils.hasText(request.youtubeUrl()) ? request.youtubeUrl().trim() : null);
        }
        if (request.websiteUrl() != null) {
            p.setWebsiteUrl(StringUtils.hasText(request.websiteUrl()) ? request.websiteUrl().trim() : null);
        }
        if (request.themeColor() != null) {
            p.setThemeColor(request.themeColor());
        }
        return profile(teacherId);
    }
}
