package org.example.be.service.material;

import lombok.RequiredArgsConstructor;
import org.example.be.entity.classroom.ClassEnrollment;
import org.example.be.entity.classroom.Classroom;
import org.example.be.repository.classroom.ClassEnrollmentRepository;
import org.example.be.repository.classroom.ClassroomRepository;
import org.example.be.repository.classroom.SubjectRepository;
import org.example.be.service.classroom.ClassroomAccess;
import org.example.be.exception.ApiException;
import org.example.be.service.storage.StorageService;
import org.example.be.entity.storage.StoredFile;
import org.example.be.repository.storage.StoredFileRepository;
import org.example.be.dto.material.MaterialDtos.FolderRequest;
import org.example.be.dto.material.MaterialDtos.FolderResponse;
import org.example.be.dto.material.MaterialDtos.MaterialDetailResponse;
import org.example.be.dto.material.MaterialDtos.MaterialResponse;
import org.example.be.dto.material.MaterialDtos.MaterialUpdateRequest;
import org.example.be.dto.material.MaterialDtos.ShareRequest;
import org.example.be.dto.material.MaterialDtos.SharedTarget;
import org.example.be.dto.material.MaterialDtos.StorageUsageResponse;
import org.example.be.dto.material.MaterialDtos.StudentMaterialResponse;
import org.example.be.dto.material.MaterialDtos.TagResponse;
import org.example.be.entity.material.Material;
import org.example.be.entity.material.MaterialFolder;
import org.example.be.entity.material.MaterialTag;
import org.example.be.repository.material.MaterialFolderRepository;
import org.example.be.repository.material.MaterialRepository;
import org.example.be.repository.material.MaterialTagRepository;
import org.example.be.service.notification.NotificationService;
import org.example.be.service.subscription.PlanQuotaService;
import org.example.be.entity.user.Student;
import org.example.be.repository.user.StudentRepository;
import org.example.be.repository.user.TeacherStudentRepository;
import org.example.be.util.FileTypes;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Module 2 drive: folders, files (local disk / S3 behind StorageService), manual tags with keyword suggestions,
 * PostgreSQL full-text search (title, description and OCR text), sharing with classes and students.
 */
@Service
@RequiredArgsConstructor
public class MaterialService {

    /** Largest folder (sum of file sizes) that can be downloaded as one zip. */
    private static final long MAX_ZIP_BYTES = 200L * 1024 * 1024;

    /** Keyword rules for tag suggestions (no AI): word in the text → suggested tag. */
    private static final Map<String, String> KEYWORD_TAGS = Map.ofEntries(
            Map.entry("de thi", "Đề thi"), Map.entry("de kiem tra", "Đề kiểm tra"), Map.entry("dap an", "Đáp án"),
            Map.entry("bai tap", "Bài tập"), Map.entry("ly thuyet", "Lý thuyết"), Map.entry("on tap", "Ôn tập"),
            Map.entry("trac nghiem", "Trắc nghiệm"), Map.entry("tu luan", "Tự luận"), Map.entry("giua ky", "Giữa kỳ"),
            Map.entry("cuoi ky", "Cuối kỳ"), Map.entry("chuyen de", "Chuyên đề"), Map.entry("vao 10", "Luyện thi vào 10"),
            Map.entry("hinh hoc", "Hình học"), Map.entry("dai so", "Đại số"), Map.entry("ngu phap", "Ngữ pháp"),
            Map.entry("tu vung", "Từ vựng"), Map.entry("grammar", "Ngữ pháp"), Map.entry("vocabulary", "Từ vựng"));

    private final MaterialFolderRepository folderRepository;
    private final MaterialRepository materialRepository;
    private final MaterialTagRepository tagRepository;
    private final StoredFileRepository fileRepository;
    private final StorageService storage;
    private final SubjectRepository subjectRepository;
    private final ClassroomRepository classroomRepository;
    private final ClassEnrollmentRepository enrollmentRepository;
    private final ClassroomAccess access;
    private final StudentRepository studentRepository;
    private final TeacherStudentRepository teacherStudentRepository;
    private final PlanQuotaService planQuotaService;
    private final NotificationService notificationService;
    private final JdbcClient jdbc;

    // ----- folders -----

    /** Teacher's folders with the number of materials directly inside. */
    @Transactional(readOnly = true)
    public List<FolderResponse> folders(Long teacherId) {
        Map<Long, Long> counts = materialRepository.findByTeacherIdAndDeletedAtIsNullOrderByCreatedAtDesc(teacherId).stream()
                .filter(m -> m.getFolderId() != null)
                .collect(Collectors.groupingBy(Material::getFolderId, Collectors.counting()));
        return folderRepository.findByTeacherIdAndDeletedAtIsNullOrderByFolderName(teacherId).stream()
                .map(f -> new FolderResponse(f.getId(), f.getFolderName(), f.getParentFolderId(), counts.getOrDefault(f.getId(), 0L)))
                .toList();
    }

    /**
     * Creates or updates a folder; the parent must be the teacher's and the folder cannot be moved into itself or a
     * descendant.
     */
    @Transactional
    public FolderResponse saveFolder(Long teacherId, Long folderId, FolderRequest request) {
        MaterialFolder folder = folderId == null ? new MaterialFolder() : requireFolder(teacherId, folderId);
        if (request.parentFolderId() != null) {
            requireFolder(teacherId, request.parentFolderId());
            Long cursor = request.parentFolderId();
            while (cursor != null) { // no cycles
                if (cursor.equals(folderId)) {
                    throw ApiException.badRequest("Không thể chuyển thư mục vào chính nó");
                }
                cursor = folderRepository.findById(cursor).map(MaterialFolder::getParentFolderId).orElse(null);
            }
        }
        folder.setTeacherId(teacherId);
        folder.setFolderName(request.folderName().trim());
        folder.setParentFolderId(request.parentFolderId());
        folderRepository.save(folder);
        return folders(teacherId).stream().filter(f -> f.id().equals(folder.getId())).findFirst().orElseThrow();
    }

    /** Soft-deletes a folder that has no sub-folders and no materials. */
    @Transactional
    public void deleteFolder(Long teacherId, Long folderId) {
        MaterialFolder folder = requireFolder(teacherId, folderId);
        if (folderRepository.existsByParentFolderIdAndDeletedAtIsNull(folderId) || materialRepository.existsByFolderIdAndDeletedAtIsNull(folderId)) {
            throw ApiException.badRequest("Thư mục còn tài liệu hoặc thư mục con");
        }
        folder.setDeletedAt(Instant.now());
    }

    // ----- materials -----

    /**
     * Teacher's materials: full-text/keyword search when a query is given, otherwise by folder (or all), optionally
     * filtered by tag.
     */
    @Transactional(readOnly = true)
    public List<MaterialResponse> materials(Long teacherId, Long folderId, boolean allFolders, Long tagId, String query) {
        List<Material> materials;
        if (query != null && !query.isBlank()) {
            List<Long> ids = jdbc.sql("""
                            select id from learning.materials
                            where teacher_id = ? and deleted_at is null
                              and (search_vector @@ plainto_tsquery('simple', ?)
                                   or lower(material_title) like ? or lower(coalesce(extracted_text, '')) like ?)
                            order by ts_rank(search_vector, plainto_tsquery('simple', ?)) desc, created_at desc
                            limit 200
                            """)
                    .params(teacherId, query.trim(), like(query), like(query), query.trim()).query(Long.class).list();
            Map<Long, Material> byId = materialRepository.findByIdInAndDeletedAtIsNull(ids).stream()
                    .collect(Collectors.toMap(Material::getId, Function.identity()));
            materials = ids.stream().map(byId::get).filter(Objects::nonNull).toList();
        } else {
            materials = materialRepository.findByTeacherIdAndDeletedAtIsNullOrderByCreatedAtDesc(teacherId).stream()
                    .filter(m -> allFolders || Objects.equals(m.getFolderId(), folderId)).toList();
        }
        if (tagId != null) {
            materials = materials.stream().filter(m -> m.getTagIds().contains(tagId)).toList();
        }
        return toResponses(teacherId, materials);
    }

    /** One material of the teacher with its extracted text. */
    @Transactional(readOnly = true)
    public MaterialDetailResponse material(Long teacherId, Long materialId) {
        Material material = requireMaterial(teacherId, materialId);
        return new MaterialDetailResponse(toResponses(teacherId, List.of(material)).getFirst(), material.getExtractedText());
    }

    /**
     * Stores an uploaded file as a material (title defaults to the file name) after checking the effective storage
     * limit (plan + add-ons; 400 when exceeded); refreshes the cached used storage.
     */
    @Transactional
    public MaterialResponse upload(Long teacherId, Long folderId, String title, String extractedText, String fileName,
                                   String contentType, byte[] content) {
        if (content.length == 0) {
            throw ApiException.badRequest("Tệp rỗng");
        }
        if (folderId != null) {
            requireFolder(teacherId, folderId);
        }
        planQuotaService.requireStorage(teacherId, content.length);
        StoredFile file = storage.store(teacherId, StoredFile.Purpose.MATERIAL, fileName, FileTypes.storedType(content, contentType), content, null);
        Material material = new Material();
        material.setTeacherId(teacherId);
        material.setFolderId(folderId);
        material.setFileId(file.getId());
        String defaultTitle = fileName == null ? "Tài liệu" : fileName.replaceAll("\\.[A-Za-z0-9]{1,6}$", "");
        material.setMaterialTitle(truncate(title == null || title.isBlank() ? defaultTitle : title.trim(), 200));
        material.setExtractedText(extractedText == null || extractedText.isBlank() ? null : extractedText);
        materialRepository.save(material);
        planQuotaService.refreshStorageUsage(teacherId);
        return toResponses(teacherId, List.of(material)).getFirst();
    }

    /** Updates material metadata; folder, subject and tags must belong to the teacher. */
    @Transactional
    public MaterialDetailResponse update(Long teacherId, Long materialId, MaterialUpdateRequest request) {
        Material material = requireMaterial(teacherId, materialId);
        if (request.folderId() != null) {
            requireFolder(teacherId, request.folderId());
        }
        if (request.subjectId() != null && subjectRepository.findById(request.subjectId())
                .filter(s -> s.getTeacherId().equals(teacherId)).isEmpty()) {
            throw ApiException.notFound("môn học");
        }
        Set<Long> tags = request.tagIds() == null ? Set.of() : new LinkedHashSet<>(request.tagIds());
        tags.forEach(id -> tagRepository.findByIdAndTeacherId(id, teacherId).orElseThrow(() -> ApiException.notFound("tag")));
        material.setMaterialTitle(request.title().trim());
        material.setMaterialDescription(blankToNull(request.description()));
        material.setFolderId(request.folderId());
        material.setSubjectId(request.subjectId());
        material.setExtractedText(blankToNull(request.extractedText()));
        material.getTagIds().clear();
        material.getTagIds().addAll(tags);
        return material(teacherId, materialId);
    }

    /** Soft-deletes a material, deletes its file and frees the storage it used. */
    @Transactional
    public void delete(Long teacherId, Long materialId) {
        Material material = requireMaterial(teacherId, materialId);
        material.setDeletedAt(Instant.now());
        fileRepository.findByIdAndDeletedAtIsNull(material.getFileId()).ifPresent(storage::delete);
        planQuotaService.refreshStorageUsage(teacherId);
    }

    /** Stored file of a material owned by the teacher. */
    @Transactional(readOnly = true)
    public StoredFile file(Long teacherId, Long materialId) {
        Material material = requireMaterial(teacherId, materialId);
        return fileRepository.findByIdAndDeletedAtIsNull(material.getFileId()).orElseThrow(() -> ApiException.notFound("tệp"));
    }

    /** Reads the bytes of a stored file. */
    public byte[] read(StoredFile file) {
        return storage.read(file);
    }

    /** Share with whole classes and/or single students (replaces the previous share list). */
    @Transactional
    public MaterialResponse share(Long teacherId, Long materialId, ShareRequest request) {
        Material material = requireMaterial(teacherId, materialId);
        Set<Long> classIds = request.classIds() == null ? Set.of() : new LinkedHashSet<>(request.classIds());
        Set<Long> studentIds = request.studentIds() == null ? Set.of() : new LinkedHashSet<>(request.studentIds());
        classIds.forEach(id -> access.requireClass(teacherId, id));
        for (Long studentId : studentIds) {
            if (!teacherStudentRepository.existsByTeacherIdAndStudentId(teacherId, studentId)) {
                throw ApiException.notFound("học viên");
            }
        }
        Set<Long> newClasses = new HashSet<>(classIds);
        newClasses.removeAll(material.getSharedClassIds());
        Set<Long> newStudents = new HashSet<>(studentIds);
        newStudents.removeAll(material.getSharedStudentIds());
        material.getSharedClassIds().clear();
        material.getSharedClassIds().addAll(classIds);
        material.getSharedStudentIds().clear();
        material.getSharedStudentIds().addAll(studentIds);
        notifyNewReaders(material, newClasses, newStudents);
        return toResponses(teacherId, List.of(material)).getFirst();
    }

    /** Notifies students (with accounts) who can now see the material, directly or through a class. */
    private void notifyNewReaders(Material material, Collection<Long> classIds, Collection<Long> studentIds) {
        Set<Long> students = new HashSet<>(studentIds);
        for (Long classId : classIds) {
            enrollmentRepository.findCurrentByClassId(classId).forEach(e -> students.add(e.getStudentId()));
        }
        studentRepository.findAllById(students).stream().map(Student::getUserId).filter(Objects::nonNull).distinct()
                .forEach(userId -> notificationService.notify(userId, "MATERIAL_SHARED", "Tài liệu mới: " + material.getMaterialTitle(),
                        null, "/learn/materials"));
    }

    // ----- tags -----

    /** Teacher's tags with usage counts. */
    @Transactional(readOnly = true)
    public List<TagResponse> tags(Long teacherId) {
        Map<Long, Long> counts = new java.util.HashMap<>();
        materialRepository.findByTeacherIdAndDeletedAtIsNullOrderByCreatedAtDesc(teacherId)
                .forEach(m -> m.getTagIds().forEach(t -> counts.merge(t, 1L, Long::sum)));
        return tagRepository.findByTeacherIdOrderByTagName(teacherId).stream()
                .map(t -> new TagResponse(t.getId(), t.getTagName(), counts.getOrDefault(t.getId(), 0L))).toList();
    }

    /** Returns the teacher's tag with this name, creating it when missing. */
    @Transactional
    public TagResponse createTag(Long teacherId, String name) {
        String clean = name.trim();
        MaterialTag tag = tagRepository.findFirstByTeacherIdAndTagNameIgnoreCase(teacherId, clean).orElseGet(() -> {
            MaterialTag created = new MaterialTag();
            created.setTeacherId(teacherId);
            created.setTagName(clean);
            return tagRepository.save(created);
        });
        return new TagResponse(tag.getId(), tag.getTagName(), 0);
    }

    /** Deletes a tag and removes it from the teacher's materials. */
    @Transactional
    public void deleteTag(Long teacherId, Long tagId) {
        MaterialTag tag = tagRepository.findByIdAndTeacherId(tagId, teacherId).orElseThrow(() -> ApiException.notFound("tag"));
        materialRepository.findByTeacherIdAndDeletedAtIsNullOrderByCreatedAtDesc(teacherId).forEach(m -> m.getTagIds().remove(tagId));
        tagRepository.delete(tag);
    }

    /** Existing tags whose name appears in the text, then keyword rules; accent-insensitive. */
    @Transactional(readOnly = true)
    public List<String> suggestTags(Long teacherId, String title, String text) {
        String haystack = fold((title == null ? "" : title) + " " + (text == null ? "" : text));
        Set<String> suggestions = new LinkedHashSet<>();
        for (MaterialTag tag : tagRepository.findByTeacherIdOrderByTagName(teacherId)) {
            if (haystack.contains(fold(tag.getTagName()))) {
                suggestions.add(tag.getTagName());
            }
        }
        KEYWORD_TAGS.forEach((keyword, tag) -> {
            if (haystack.contains(keyword)) {
                suggestions.add(tag);
            }
        });
        java.util.regex.Matcher grade = java.util.regex.Pattern.compile("\\blop (\\d{1,2})\\b").matcher(haystack);
        if (grade.find()) {
            suggestions.add("Lớp " + grade.group(1));
        }
        java.util.regex.Matcher chapter = java.util.regex.Pattern.compile("\\bchuong (\\d{1,2})\\b").matcher(haystack);
        if (chapter.find()) {
            suggestions.add("Chương " + chapter.group(1));
        }
        return suggestions.stream().limit(10).toList();
    }

    /**
     * Storage used by all the teacher's quota files (materials, report templates, public page images) against the
     * effective limit (plan + add-ons; null = unlimited); the document/image/other split covers materials only and
     * otherFileBytes the remaining quota files.
     */
    @Transactional(readOnly = true)
    public StorageUsageResponse storageUsage(Long teacherId) {
        long used = planQuotaService.storageUsed(teacherId);
        Map<String, Object> split = jdbc.sql("""
                        select coalesce(sum(f.size_bytes) filter (where f.content_type like 'image/%'), 0) as images,
                               coalesce(sum(f.size_bytes) filter (where f.content_type = 'application/pdf'
                                   or f.content_type like 'text/%' or f.content_type like 'application/msword%'
                                   or f.content_type like 'application/vnd.openxmlformats%'
                                   or f.content_type like 'application/vnd.ms-%'), 0) as documents,
                               coalesce(sum(f.size_bytes), 0) as total
                        from learning.materials m join platform.stored_files f on f.id = m.file_id
                        where m.teacher_id = ? and m.deleted_at is null and f.deleted_at is null
                        """).param(teacherId).query().singleRow();
        long images = ((Number) split.get("images")).longValue();
        long documents = ((Number) split.get("documents")).longValue();
        long total = ((Number) split.get("total")).longValue();
        return new StorageUsageResponse(used, planQuotaService.effectiveStorageLimit(teacherId), documents, images,
                Math.max(0, total - images - documents), Math.max(0, used - total));
    }

    /** Counts a student opening (inline preview) or downloading a material; never touched by JPA. */
    @Transactional
    public void recordStudentAccess(Long materialId, boolean inline) {
        jdbc.sql(inline
                        ? "update learning.materials set view_count = view_count + 1 where id = ?"
                        : "update learning.materials set download_count = download_count + 1 where id = ?")
                .param(materialId).update();
    }

    /**
     * Zip of every material in a folder of the teacher and its sub-folders (paths follow the folder tree, duplicate
     * names get a number). Refused above 200 MB.
     */
    @Transactional(readOnly = true)
    public FileDownloadResponse zipFolder(Long teacherId, Long folderId) {
        MaterialFolder root = requireFolder(teacherId, folderId);
        List<MaterialFolder> folders = folderRepository.findByTeacherIdAndDeletedAtIsNullOrderByFolderName(teacherId);
        Map<Long, String> paths = new HashMap<>();
        paths.put(root.getId(), "");
        boolean grew = true;
        while (grew) { // breadth-first: give every descendant folder its relative path
            grew = false;
            for (MaterialFolder f : folders) {
                if (!paths.containsKey(f.getId()) && f.getParentFolderId() != null && paths.containsKey(f.getParentFolderId())) {
                    paths.put(f.getId(), paths.get(f.getParentFolderId()) + safeName(f.getFolderName()) + "/");
                    grew = true;
                }
            }
        }
        List<Material> materials = materialRepository.findByTeacherIdAndDeletedAtIsNullOrderByCreatedAtDesc(teacherId).stream()
                .filter(m -> m.getFolderId() != null && paths.containsKey(m.getFolderId())).toList();
        Map<Long, StoredFile> files = fileRepository.findAllById(materials.stream().map(Material::getFileId).toList()).stream()
                .filter(f -> f.getDeletedAt() == null).collect(Collectors.toMap(StoredFile::getId, Function.identity()));
        long total = files.values().stream().mapToLong(StoredFile::getSizeBytes).sum();
        if (total > MAX_ZIP_BYTES) {
            throw ApiException.badRequest("Thư mục quá lớn để tải một lần (tối đa " + mb(MAX_ZIP_BYTES) + " MB)");
        }
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        Set<String> used = new HashSet<>();
        try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(out, java.nio.charset.StandardCharsets.UTF_8)) {
            for (Material m : materials) {
                StoredFile file = files.get(m.getFileId());
                if (file == null) {
                    continue;
                }
                String name = paths.get(m.getFolderId()) + safeName(file.getOriginalFileName());
                for (int n = 2; !used.add(name); n++) {
                    int dot = name.lastIndexOf('.');
                    String base = dot > name.lastIndexOf('/') ? name.substring(0, dot) : name;
                    String ext = dot > name.lastIndexOf('/') ? name.substring(dot) : "";
                    name = base.replaceAll(" \\(\\d+\\)$", "") + " (" + n + ")" + ext;
                }
                zip.putNextEntry(new java.util.zip.ZipEntry(name));
                zip.write(storage.read(file));
                zip.closeEntry();
            }
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return new FileDownloadResponse(safeName(root.getFolderName()) + ".zip", out.toByteArray());
    }

    /** Zip file name and content. */
    public record FileDownloadResponse(String fileName, byte[] content) {
    }

    /** File or folder name without characters that are invalid in zip paths. */
    private static String safeName(String name) {
        String clean = name == null ? "" : name.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return clean.isEmpty() ? "tai-lieu" : clean;
    }

    // ----- student side -----

    /** Materials shared with the student or their current classes, limited to their current teachers. */
    @Transactional(readOnly = true)
    public List<StudentMaterialResponse> forStudent(Long userId) {
        Student student = studentRepository.findByUserId(userId).orElseThrow(() -> ApiException.notFound("hồ sơ học viên"));
        List<ClassEnrollment> enrollments = enrollmentRepository.findByStudentIdAndDeletedAtIsNull(student.getId()).stream()
                .filter(e -> e.getEnrollmentStatus() != ClassEnrollment.Status.WITHDRAWN).toList();
        Set<Long> classIds = enrollments.stream().map(ClassEnrollment::getClassId).collect(Collectors.toSet());
        Set<Long> teacherIds = enrollments.stream().map(ClassEnrollment::getTeacherId).collect(Collectors.toSet());
        List<Material> materials = materialRepository.findVisibleToStudent(classIds.isEmpty() ? Set.of(-1L) : classIds, student.getId())
                .stream().filter(m -> teacherIds.contains(m.getTeacherId())).toList();
        Map<Long, String> classNames = classroomRepository.findAllById(classIds).stream()
                .collect(Collectors.toMap(Classroom::getId, Classroom::getClassName));
        Map<Long, StoredFile> files = fileRepository.findAllById(materials.stream().map(Material::getFileId).toList()).stream()
                .collect(Collectors.toMap(StoredFile::getId, Function.identity()));
        Map<Long, String> teacherNames = teacherNames(materials.stream().map(Material::getTeacherId).collect(Collectors.toSet()));
        List<StudentMaterialResponse> result = new ArrayList<>();
        for (Material m : materials) {
            StoredFile f = files.get(m.getFileId());
            if (f == null || f.getDeletedAt() != null) {
                continue;
            }
            result.add(new StudentMaterialResponse(m.getId(), m.getMaterialTitle(), m.getMaterialDescription(),
                    teacherNames.get(m.getTeacherId()), f.getOriginalFileName(), f.getContentType(), f.getSizeBytes(),
                    m.getSharedClassIds().stream().filter(classIds::contains).map(classNames::get).filter(Objects::nonNull).toList(),
                    m.getUpdatedAt()));
        }
        return result;
    }

    /** Stored file of a material visible to the student; 404 otherwise. */
    @Transactional(readOnly = true)
    public StoredFile fileForStudent(Long userId, Long materialId) {
        if (forStudent(userId).stream().noneMatch(m -> m.id().equals(materialId))) {
            throw ApiException.notFound("tài liệu");
        }
        Material material = materialRepository.findById(materialId).orElseThrow();
        return fileRepository.findByIdAndDeletedAtIsNull(material.getFileId()).orElseThrow(() -> ApiException.notFound("tệp"));
    }

    // ----- helpers -----

    /** Maps materials to DTOs with folder, tags, file info, subject and share targets. */
    private List<MaterialResponse> toResponses(Long teacherId, List<Material> materials) {
        if (materials.isEmpty()) {
            return List.of();
        }
        Map<Long, String> folders = folderRepository.findByTeacherIdAndDeletedAtIsNullOrderByFolderName(teacherId).stream()
                .collect(Collectors.toMap(MaterialFolder::getId, MaterialFolder::getFolderName));
        Map<Long, MaterialTag> tags = tagRepository.findByTeacherIdOrderByTagName(teacherId).stream()
                .collect(Collectors.toMap(MaterialTag::getId, Function.identity()));
        Map<Long, StoredFile> files = fileRepository.findAllById(materials.stream().map(Material::getFileId).toList()).stream()
                .collect(Collectors.toMap(StoredFile::getId, Function.identity()));
        Map<Long, String> subjects = subjectRepository.findByTeacherIdAndDeletedAtIsNullOrderBySubjectName(teacherId).stream()
                .collect(Collectors.toMap(s -> s.getId(), s -> s.getSubjectName()));
        Map<Long, String> classes = classroomRepository.findAllById(materials.stream()
                        .flatMap(m -> m.getSharedClassIds().stream()).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(Classroom::getId, Classroom::getClassName));
        Map<Long, String> students = studentRepository.findAllById(materials.stream()
                        .flatMap(m -> m.getSharedStudentIds().stream()).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(Student::getId, Student::getDisplayName));
        return materials.stream().map(m -> {
            StoredFile f = files.get(m.getFileId());
            return new MaterialResponse(m.getId(), m.getMaterialTitle(), m.getMaterialDescription(), m.getFolderId(),
                    folders.get(m.getFolderId()), m.getSubjectId(), subjects.get(m.getSubjectId()),
                    m.getTagIds().stream().map(tags::get).filter(Objects::nonNull)
                            .map(t -> new TagResponse(t.getId(), t.getTagName(), 0)).toList(),
                    f != null ? f.getOriginalFileName() : null, f != null ? f.getContentType() : null,
                    f != null ? f.getSizeBytes() : 0, m.getExtractedText() != null,
                    m.getSharedClassIds().stream().map(id -> new SharedTarget(id, classes.get(id))).toList(),
                    m.getSharedStudentIds().stream().map(id -> new SharedTarget(id, students.get(id))).toList(),
                    m.getCreatedAt(), m.getViewCount(), m.getDownloadCount());
        }).toList();
    }

    /** Teacher display names by user id. */
    private Map<Long, String> teacherNames(Set<Long> teacherIds) {
        if (teacherIds.isEmpty()) {
            return Map.of();
        }
        return jdbc.sql("select user_id, full_name from identity.teacher_profiles where user_id in (:ids)")
                .param("ids", teacherIds)
                .query((rs, i) -> Map.entry(rs.getLong("user_id"), rs.getString("full_name"))).list().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    /** Loads a folder owned by the teacher; 404 otherwise. */
    private MaterialFolder requireFolder(Long teacherId, Long folderId) {
        return folderRepository.findByIdAndTeacherIdAndDeletedAtIsNull(folderId, teacherId)
                .orElseThrow(() -> ApiException.notFound("thư mục"));
    }

    /** Loads a material owned by the teacher; 404 otherwise. */
    private Material requireMaterial(Long teacherId, Long materialId) {
        return materialRepository.findByIdAndTeacherIdAndDeletedAtIsNull(materialId, teacherId)
                .orElseThrow(() -> ApiException.notFound("tài liệu"));
    }

    /** Lower-cases and strips Vietnamese diacritics for keyword matching. */
    private static String fold(String text) {
        return Normalizer.normalize(text.toLowerCase(Locale.ROOT).replace('đ', 'd'), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replaceAll("\\s+", " ");
    }

    /** SQL LIKE pattern for a lower-cased query. */
    private static String like(String query) {
        return "%" + query.trim().toLowerCase(Locale.ROOT) + "%";
    }

    /** Bytes to whole megabytes. */
    private static long mb(long bytes) {
        return bytes / (1024 * 1024);
    }

    /** Cuts the value to at most {@code max} characters. */
    private static String truncate(String value, int max) {
        return value.length() > max ? value.substring(0, max) : value;
    }

    /** Trimmed value, or null when blank. */
    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
