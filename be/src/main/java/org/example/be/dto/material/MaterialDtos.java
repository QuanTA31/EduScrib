package org.example.be.dto.material;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.Set;

public final class MaterialDtos {

    /** Holder of nested DTO records; not instantiable. */
    private MaterialDtos() {
    }

    public record FolderRequest(@NotBlank(message = "Nhập tên thư mục") @Size(max = 150) String folderName, Long parentFolderId) {
    }

    public record FolderResponse(Long id, String folderName, Long parentFolderId, long materialCount) {
    }

    public record TagResponse(Long id, String tagName, long materialCount) {
    }

    public record TagRequest(@NotBlank(message = "Nhập tên tag") @Size(max = 50) String tagName) {
    }

    public record MaterialUpdateRequest(@NotBlank(message = "Nhập tên tài liệu") @Size(max = 200) String title,
                                        @Size(max = 5000) String description, Long folderId, Long subjectId,
                                        Set<Long> tagIds, @Size(max = 200_000) String extractedText) {
    }

    public record ShareRequest(Set<Long> classIds, Set<Long> studentIds) {
    }

    public record SharedTarget(Long id, String name) {
    }

    public record MaterialResponse(Long id, String title, String description, Long folderId, String folderName,
                                   Long subjectId, String subjectName, List<TagResponse> tags, String fileName,
                                   String contentType, long sizeBytes, boolean hasExtractedText,
                                   List<SharedTarget> sharedClasses, List<SharedTarget> sharedStudents, Instant createdAt,
                                   int viewCount, int downloadCount) {
    }

    public record MaterialDetailResponse(MaterialResponse material, String extractedText) {
    }

    /**
     * Used storage of every quota file, effective limit (plan + add-ons; null = unlimited), how the materials split by
     * type, and otherFileBytes = report templates + public page images.
     */
    public record StorageUsageResponse(long usedBytes, Long limitBytes, long documentBytes, long imageBytes,
                                       long otherBytes, long otherFileBytes) {
    }

    public record TagSuggestRequest(@Size(max = 200) String title, @Size(max = 200_000) String text) {
    }

    public record StudentMaterialResponse(Long id, String title, String description, String teacherName, String fileName,
                                          String contentType, long sizeBytes, List<String> classNames, Instant sharedAt) {
    }
}
