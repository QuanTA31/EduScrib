package org.example.be.dto.portfolio;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.example.be.entity.portfolio.EnrollmentLead;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class PortfolioDtos {

    /** Holder of nested DTO records; not instantiable. */
    private PortfolioDtos() {
    }

    public record PublicExperience(String title, String organization, Integer startYear, Integer endYear, String description) {
    }

    /** weeklySchedule is raw JSON [{dayOfWeek,startTime,endTime}] from the public view. */
    public record PublicClass(Long classId, String className, String subjectName, String gradeLevel,
                              String publicDescription, LocalDate startDate, Integer capacity, Long seatsRemaining,
                              String feeModel, Long feeAmount, String weeklyScheduleJson) {
    }

    public record PublicTeacherPage(String slug, String fullName, String headline, String biography,
                                    List<PublicExperience> experiences, List<PublicClass> openClasses,
                                    String honorific, String slogan, Integer yearsOfExperience, String facebookUrl,
                                    String youtubeUrl, String websiteUrl, String themeColor, boolean hasAvatar,
                                    boolean hasCover) {
    }

    public record LeadRequest(
            @NotBlank(message = "Vui lòng nhập họ tên") @Size(max = 150) String contactName,
            @Size(max = 150) String studentName,
            @Pattern(regexp = "^$|^[0-9+ .()\\-]{8,25}$", message = "Số điện thoại không hợp lệ") String phoneNumber,
            @Email(message = "Email không hợp lệ") @Size(max = 255) String email,
            @Size(max = 2000) String message,
            Long classId) {
    }

    public record LeadResponse(Long id, Long classId, String className, String contactName, String studentName,
                               String phoneNumber, String email, String message, EnrollmentLead.Status status,
                               String teacherNote, Instant createdAt, Long convertedStudentId) {
    }

    public record UpdateLeadRequest(@NotNull EnrollmentLead.Status status, String teacherNote) {
    }

    /** Turns an enquiry into a managed student profile, optionally enrolled in a class right away. */
    public record ConvertLeadRequest(Long classId, @Size(max = 100) String studentName) {
    }

    /** Numbers on top of the enquiry list. */
    public record LeadSummaryResponse(long total, long newLeads, long contacted, long enrolled, long dropped,
                                      long newThisWeek, int conversionPercent) {
    }

    public record TeacherProfileResponse(String fullName, String phoneNumber, String publicSlug, String headline,
                                         String biography, boolean profilePublic, String email, String honorific,
                                         String slogan, Integer yearsOfExperience, String facebookUrl, String youtubeUrl,
                                         String websiteUrl, String themeColor, boolean hasAvatar, boolean hasCover) {
    }

    /** A degree, certificate or work experience shown on the public page. */
    public record ExperienceRequest(@NotBlank(message = "Nhập tên bằng cấp / kinh nghiệm") @Size(max = 200) String title,
                                    @Size(max = 200) String organization,
                                    @Min(1950) @Max(2100) Integer startYear,
                                    @Min(1950) @Max(2100) Integer endYear,
                                    @Size(max = 2000) String description,
                                    Integer displayOrder) {
    }

    public record ExperienceResponse(Long id, String title, String organization, Integer startYear, Integer endYear,
                                     String description, int displayOrder) {
    }

    public record TeacherProfileRequest(
            @NotBlank(message = "Vui lòng nhập họ tên") @Size(max = 150) String fullName,
            @Size(max = 20) String phoneNumber,
            @NotBlank @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$", message = "Đường dẫn chỉ gồm chữ thường, số và dấu gạch ngang")
            @Size(max = 60) String publicSlug,
            @Size(max = 200) String headline,
            String biography,
            boolean profilePublic,
            @Size(max = 30) String honorific,
            @Size(max = 200) String slogan,
            @Min(0) @Max(80) Integer yearsOfExperience,
            @Size(max = 300) @Pattern(regexp = "^$|^https?://.+", message = "Liên kết phải bắt đầu bằng http:// hoặc https://") String facebookUrl,
            @Size(max = 300) @Pattern(regexp = "^$|^https?://.+", message = "Liên kết phải bắt đầu bằng http:// hoặc https://") String youtubeUrl,
            @Size(max = 300) @Pattern(regexp = "^$|^https?://.+", message = "Liên kết phải bắt đầu bằng http:// hoặc https://") String websiteUrl,
            /** INDIGO, PURPLE, TERRACOTTA or MIDNIGHT; null keeps the current colour. */
            @Pattern(regexp = "^(INDIGO|PURPLE|TERRACOTTA|MIDNIGHT)$", message = "Màu giao diện không hợp lệ") String themeColor) {

        /** Request with only the original profile fields (portfolio extras unchanged). */
        public TeacherProfileRequest(String fullName, String phoneNumber, String publicSlug, String headline,
                                     String biography, boolean profilePublic) {
            this(fullName, phoneNumber, publicSlug, headline, biography, profilePublic, null, null, null, null, null, null,
                    null);
        }
    }
}
