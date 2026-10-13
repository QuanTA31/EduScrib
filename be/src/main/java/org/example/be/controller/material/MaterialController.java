package org.example.be.controller.material;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.example.be.auth.security.AuthenticatedUser;
import org.example.be.entity.storage.StoredFile;
import org.example.be.util.Downloads;
import org.example.be.dto.material.MaterialDtos.FolderRequest;
import org.example.be.dto.material.MaterialDtos.FolderResponse;
import org.example.be.dto.material.MaterialDtos.MaterialDetailResponse;
import org.example.be.dto.material.MaterialDtos.MaterialResponse;
import org.example.be.dto.material.MaterialDtos.MaterialUpdateRequest;
import org.example.be.dto.material.MaterialDtos.ShareRequest;
import org.example.be.dto.material.MaterialDtos.StorageUsageResponse;
import org.example.be.dto.material.MaterialDtos.StudentMaterialResponse;
import org.example.be.dto.material.MaterialDtos.TagRequest;
import org.example.be.dto.material.MaterialDtos.TagResponse;
import org.example.be.dto.material.MaterialDtos.TagSuggestRequest;
import org.example.be.service.material.MaterialService;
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

@RestController
@RequiredArgsConstructor
public class MaterialController {

    private final MaterialService materialService;

    /** GET /api/v1/teacher/material-folders — teacher only; folder tree with material counts. */
    @GetMapping("/api/v1/teacher/material-folders")
    public List<FolderResponse> folders() {
        return materialService.folders(teacherId());
    }

    /** POST /api/v1/teacher/material-folders — teacher only; creates a folder. */
    @PostMapping("/api/v1/teacher/material-folders")
    public FolderResponse createFolder(@Valid @RequestBody FolderRequest request) {
        return materialService.saveFolder(teacherId(), null, request);
    }

    /** PUT /api/v1/teacher/material-folders/{folderId} — teacher only; renames or moves a folder (no cycles). */
    @PutMapping("/api/v1/teacher/material-folders/{folderId}")
    public FolderResponse updateFolder(@PathVariable Long folderId, @Valid @RequestBody FolderRequest request) {
        return materialService.saveFolder(teacherId(), folderId, request);
    }

    /** DELETE /api/v1/teacher/material-folders/{folderId} — teacher only; deletes an empty folder. */
    @DeleteMapping("/api/v1/teacher/material-folders/{folderId}")
    public void deleteFolder(@PathVariable Long folderId) {
        materialService.deleteFolder(teacherId(), folderId);
    }

    /**
     * GET /api/v1/teacher/materials — teacher only; materials of a folder (or all) filtered by tag and full-text query.
     */
    @GetMapping("/api/v1/teacher/materials")
    public List<MaterialResponse> materials(@RequestParam(required = false) Long folderId,
                                            @RequestParam(defaultValue = "false") boolean all,
                                            @RequestParam(required = false) Long tagId,
                                            @RequestParam(required = false) String q) {
        return materialService.materials(teacherId(), folderId, all, tagId, q);
    }

    /** GET /api/v1/teacher/materials/storage — teacher only; storage used and the plan's limit. */
    @GetMapping("/api/v1/teacher/materials/storage")
    public StorageUsageResponse storage() {
        return materialService.storageUsage(teacherId());
    }

    /**
     * POST /api/v1/teacher/materials — teacher only; uploads a file (multipart) with optional OCR text, within the
     * plan's storage limit.
     */
    @PostMapping(value = "/api/v1/teacher/materials", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public MaterialResponse upload(@RequestPart("file") MultipartFile file,
                                   @RequestParam(required = false) Long folderId,
                                   @RequestParam(required = false) String title,
                                   @RequestParam(required = false) String extractedText) throws IOException {
        return materialService.upload(teacherId(), folderId, title, extractedText, file.getOriginalFilename(),
                file.getContentType(), file.getBytes());
    }

    /** GET /api/v1/teacher/materials/{materialId} — teacher only; material detail including extracted text. */
    @GetMapping("/api/v1/teacher/materials/{materialId}")
    public MaterialDetailResponse material(@PathVariable Long materialId) {
        return materialService.material(teacherId(), materialId);
    }

    /**
     * PUT /api/v1/teacher/materials/{materialId} — teacher only; edits title, description, folder, subject, tags and
     * text.
     */
    @PutMapping("/api/v1/teacher/materials/{materialId}")
    public MaterialDetailResponse update(@PathVariable Long materialId, @Valid @RequestBody MaterialUpdateRequest request) {
        return materialService.update(teacherId(), materialId, request);
    }

    /** DELETE /api/v1/teacher/materials/{materialId} — teacher only; deletes a material and its file. */
    @DeleteMapping("/api/v1/teacher/materials/{materialId}")
    public void delete(@PathVariable Long materialId) {
        materialService.delete(teacherId(), materialId);
    }

    /**
     * PUT /api/v1/teacher/materials/{materialId}/shares — teacher only; shares with classes and/or students (new
     * readers are notified).
     */
    @PutMapping("/api/v1/teacher/materials/{materialId}/shares")
    public MaterialResponse share(@PathVariable Long materialId, @RequestBody ShareRequest request) {
        return materialService.share(teacherId(), materialId, request);
    }

    /** GET /api/v1/teacher/materials/{materialId}/file — teacher only; downloads or previews the file. */
    @GetMapping("/api/v1/teacher/materials/{materialId}/file")
    public ResponseEntity<byte[]> file(@PathVariable Long materialId) {
        return download(materialService.file(teacherId(), materialId));
    }

    /** GET /api/v1/teacher/material-tags — teacher only; tags with usage counts. */
    @GetMapping("/api/v1/teacher/material-tags")
    public List<TagResponse> tags() {
        return materialService.tags(teacherId());
    }

    /**
     * POST /api/v1/teacher/material-tags — teacher only; creates a tag (returns the existing one with the same name).
     */
    @PostMapping("/api/v1/teacher/material-tags")
    public TagResponse createTag(@Valid @RequestBody TagRequest request) {
        return materialService.createTag(teacherId(), request.tagName());
    }

    /** DELETE /api/v1/teacher/material-tags/{tagId} — teacher only; deletes a tag and removes it from materials. */
    @DeleteMapping("/api/v1/teacher/material-tags/{tagId}")
    public void deleteTag(@PathVariable Long tagId) {
        materialService.deleteTag(teacherId(), tagId);
    }

    /** POST /api/v1/teacher/material-tags/suggest — teacher only; suggests tags from title and text keywords. */
    @PostMapping("/api/v1/teacher/material-tags/suggest")
    public List<String> suggestTags(@Valid @RequestBody TagSuggestRequest request) {
        return materialService.suggestTags(teacherId(), request.title(), request.text());
    }

    /** GET /api/v1/student/materials — student only; materials shared with the student or their classes. */
    @GetMapping("/api/v1/student/materials")
    public List<StudentMaterialResponse> studentMaterials() {
        return materialService.forStudent(AuthenticatedUser.currentUserId());
    }

    /**
     * GET /api/v1/student/materials/{materialId}/file — student only; downloads a material shared with them (404
     * otherwise).
     */
    @GetMapping("/api/v1/student/materials/{materialId}/file")
    public ResponseEntity<byte[]> studentFile(@PathVariable Long materialId) {
        StoredFile file = materialService.fileForStudent(AuthenticatedUser.currentUserId(), materialId);
        ResponseEntity<byte[]> response = download(file);
        materialService.recordStudentAccess(materialId, isInline(file));
        return response;
    }

    /** GET /api/v1/teacher/material-folders/{folderId}/zip — teacher only; the folder and its sub-folders as one zip. */
    @GetMapping("/api/v1/teacher/material-folders/{folderId}/zip")
    public ResponseEntity<byte[]> zipFolder(@PathVariable Long folderId) {
        MaterialService.FileDownloadResponse zip = materialService.zipFolder(teacherId(), folderId);
        return Downloads.attachment(zip.content(), MediaType.parseMediaType("application/zip"), zip.fileName());
    }

    /** Serves images and PDFs inline (preview) and other types as attachments. */
    private ResponseEntity<byte[]> download(StoredFile file) {
        MediaType type = mediaType(file);
        return isInline(file) ? Downloads.inline(materialService.read(file), type, file.getOriginalFileName())
                : Downloads.attachment(materialService.read(file), type, file.getOriginalFileName());
    }

    /** Content type of the file, or octet-stream when it cannot be parsed. */
    private static MediaType mediaType(StoredFile file) {
        try {
            return MediaType.parseMediaType(file.getContentType());
        } catch (RuntimeException e) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
    }

    /** Images and PDFs are shown in the browser; everything else is downloaded. */
    private static boolean isInline(StoredFile file) {
        MediaType type = mediaType(file);
        return type.getType().equals("image") || MediaType.APPLICATION_PDF.includes(type);
    }

    /** Id of the signed-in teacher. */
    private static Long teacherId() {
        return AuthenticatedUser.currentUserId();
    }
}
