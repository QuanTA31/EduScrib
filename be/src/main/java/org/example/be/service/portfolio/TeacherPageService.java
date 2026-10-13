package org.example.be.service.portfolio;

import lombok.RequiredArgsConstructor;
import org.example.be.exception.ApiException;
import org.example.be.service.storage.StorageService;
import org.example.be.entity.storage.StoredFile;
import org.example.be.repository.storage.StoredFileRepository;
import org.example.be.dto.portfolio.PortfolioDtos.ExperienceRequest;
import org.example.be.dto.portfolio.PortfolioDtos.ExperienceResponse;
import org.example.be.entity.user.TeacherExperience;
import org.example.be.entity.user.TeacherProfile;
import org.example.be.repository.user.TeacherExperienceRepository;
import org.example.be.repository.user.TeacherProfileRepository;
import org.example.be.service.subscription.PlanQuotaService;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Set;

/** Public-page content of a teacher besides the profile text: avatar, cover image and degrees / experiences. */
@Service
@RequiredArgsConstructor
public class TeacherPageService {

    private static final long MAX_IMAGE_BYTES = 5L * 1024 * 1024;
    private static final Set<String> IMAGE_TYPES = Set.of("image/png", "image/jpeg", "image/webp", "image/gif");

    private final TeacherProfileRepository teacherProfileRepository;
    private final TeacherExperienceRepository experienceRepository;
    private final StoredFileRepository fileRepository;
    private final StorageService storage;
    private final PlanQuotaService planQuotaService;
    private final JdbcClient jdbc;

    // ----- avatar & cover -----

    /**
     * Stores a new avatar (TEACHER_AVATAR) or cover (TEACHER_COVER) image (PNG, JPEG, WEBP or GIF, at most 5 MB) and
     * deletes the previous one. The image counts towards the storage quota: only the size difference with the previous
     * image must fit (400 otherwise); the cached used storage is refreshed.
     */
    @Transactional
    public void uploadImage(Long teacherId, StoredFile.Purpose purpose, String fileName, String contentType, byte[] content) {
        requireImagePurpose(purpose);
        if (content.length == 0) {
            throw ApiException.badRequest("Tệp rỗng");
        }
        if (contentType == null || !IMAGE_TYPES.contains(contentType.toLowerCase())) {
            throw ApiException.badRequest("Chỉ nhận ảnh PNG, JPG, WEBP hoặc GIF");
        }
        if (content.length > MAX_IMAGE_BYTES) {
            throw ApiException.badRequest("Ảnh tối đa 5 MB");
        }
        TeacherProfile profile = teacherProfileRepository.findById(teacherId).orElseThrow();
        Long previous = purpose == StoredFile.Purpose.TEACHER_AVATAR ? profile.getAvatarFileId() : profile.getCoverFileId();
        long previousSize = previous == null ? 0
                : fileRepository.findByIdAndDeletedAtIsNull(previous).map(StoredFile::getSizeBytes).orElse(0L);
        planQuotaService.requireStorage(teacherId, content.length - previousSize);
        StoredFile file = storage.store(teacherId, purpose, fileName, contentType, content, null);
        if (purpose == StoredFile.Purpose.TEACHER_AVATAR) {
            profile.setAvatarFileId(file.getId());
        } else {
            profile.setCoverFileId(file.getId());
        }
        deleteFile(previous);
        planQuotaService.refreshStorageUsage(teacherId);
    }

    /** Removes the avatar or cover image of the teacher (no-op when there is none) and frees its storage. */
    @Transactional
    public void deleteImage(Long teacherId, StoredFile.Purpose purpose) {
        requireImagePurpose(purpose);
        TeacherProfile profile = teacherProfileRepository.findById(teacherId).orElseThrow();
        Long previous = purpose == StoredFile.Purpose.TEACHER_AVATAR ? profile.getAvatarFileId() : profile.getCoverFileId();
        if (purpose == StoredFile.Purpose.TEACHER_AVATAR) {
            profile.setAvatarFileId(null);
        } else {
            profile.setCoverFileId(null);
        }
        deleteFile(previous);
        planQuotaService.refreshStorageUsage(teacherId);
    }

    /** The teacher's own avatar or cover file; null when not set. */
    @Transactional(readOnly = true)
    public StoredFile teacherImage(Long teacherId, StoredFile.Purpose purpose) {
        requireImagePurpose(purpose);
        TeacherProfile profile = teacherProfileRepository.findById(teacherId).orElseThrow();
        Long fileId = purpose == StoredFile.Purpose.TEACHER_AVATAR ? profile.getAvatarFileId() : profile.getCoverFileId();
        return fileId == null ? null : fileRepository.findByIdAndDeletedAtIsNull(fileId).orElse(null);
    }

    /** Avatar or cover of a public teacher page by slug; null when the page is not public or has no image. */
    @Transactional(readOnly = true)
    public StoredFile publicImage(String slug, StoredFile.Purpose purpose) {
        requireImagePurpose(purpose);
        Long teacherId = jdbc.sql("select teacher_id from public_site.public_teacher_profiles_view where public_slug = ?")
                .param(slug).query(Long.class).optional().orElse(null);
        return teacherId == null ? null : teacherImage(teacherId, purpose);
    }

    /** Reads the bytes of a stored image. */
    public byte[] read(StoredFile file) {
        return storage.read(file);
    }

    // ----- degrees & experiences -----

    /** The teacher's degrees / experiences in display order. */
    @Transactional(readOnly = true)
    public List<ExperienceResponse> experiences(Long teacherId) {
        return experienceRepository.findByTeacherIdOrderByDisplayOrderAscIdAsc(teacherId).stream()
                .map(TeacherPageService::toResponse).toList();
    }

    /** Creates ({@code experienceId} null) or updates one of the teacher's entries; the end year cannot precede the start. */
    @Transactional
    public ExperienceResponse saveExperience(Long teacherId, Long experienceId, ExperienceRequest request) {
        if (request.startYear() != null && request.endYear() != null && request.endYear() < request.startYear()) {
            throw ApiException.badRequest("Năm kết thúc phải sau năm bắt đầu");
        }
        TeacherExperience experience = experienceId == null ? new TeacherExperience() : requireExperience(teacherId, experienceId);
        experience.setTeacherId(teacherId);
        experience.setTitle(request.title().trim());
        experience.setOrganization(StringUtils.hasText(request.organization()) ? request.organization().trim() : null);
        experience.setStartYear(request.startYear() == null ? null : request.startYear().shortValue());
        experience.setEndYear(request.endYear() == null ? null : request.endYear().shortValue());
        experience.setDescription(StringUtils.hasText(request.description()) ? request.description().trim() : null);
        if (request.displayOrder() != null) {
            experience.setDisplayOrder(request.displayOrder());
        } else if (experienceId == null) {
            experience.setDisplayOrder(experienceRepository.findByTeacherIdOrderByDisplayOrderAscIdAsc(teacherId).size());
        }
        return toResponse(experienceRepository.save(experience));
    }

    /** Deletes one of the teacher's entries; 404 for other teachers' entries. */
    @Transactional
    public void deleteExperience(Long teacherId, Long experienceId) {
        experienceRepository.delete(requireExperience(teacherId, experienceId));
    }

    // ----- helpers -----

    /** Loads an entry owned by the teacher; 404 otherwise. */
    private TeacherExperience requireExperience(Long teacherId, Long experienceId) {
        return experienceRepository.findByIdAndTeacherId(experienceId, teacherId)
                .orElseThrow(() -> ApiException.notFound("bằng cấp / kinh nghiệm"));
    }

    /** Only avatar and cover purposes are handled here. */
    private static void requireImagePurpose(StoredFile.Purpose purpose) {
        if (purpose != StoredFile.Purpose.TEACHER_AVATAR && purpose != StoredFile.Purpose.TEACHER_COVER) {
            throw new IllegalArgumentException("Unsupported image purpose " + purpose);
        }
    }

    /** Deletes a replaced image file, if any. */
    private void deleteFile(Long fileId) {
        if (fileId != null) {
            fileRepository.findByIdAndDeletedAtIsNull(fileId).ifPresent(storage::delete);
        }
    }

    /** Maps an entry to its DTO. */
    private static ExperienceResponse toResponse(TeacherExperience e) {
        return new ExperienceResponse(e.getId(), e.getTitle(), e.getOrganization(),
                e.getStartYear() == null ? null : e.getStartYear().intValue(),
                e.getEndYear() == null ? null : e.getEndYear().intValue(), e.getDescription(), e.getDisplayOrder());
    }
}
