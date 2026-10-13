package org.example.be.service.storage;

import org.example.be.entity.storage.StoredFile;
import org.example.be.repository.storage.StoredFileRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.example.be.config.EduscribProperties;
import org.example.be.exception.ApiException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class LocalDiskStorageService implements StorageService {

    private final StoredFileRepository fileRepository;
    private final EduscribProperties properties;

    /** Writes the bytes under purpose/yyyy/MM/uuid.ext and records the file with its checksum. */
    @Override
    @Transactional
    public StoredFile store(Long ownerUserId, StoredFile.Purpose purpose, String originalFileName, String contentType,
                            byte[] content, Instant expiresAt) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        String safeName = originalFileName == null ? "file" : originalFileName.replaceAll("[\\\\/:*?\"<>|]", "_");
        String extension = safeName.contains(".") ? safeName.substring(safeName.lastIndexOf('.')).toLowerCase() : "";
        String key = "%s/%d/%02d/%s%s".formatted(purpose.name().toLowerCase(), today.getYear(), today.getMonthValue(),
                UUID.randomUUID(), extension.length() <= 10 ? extension : "");
        Path target = resolve(key);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, content);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot store file " + key, e);
        }
        StoredFile file = new StoredFile();
        file.setOwnerUserId(ownerUserId);
        file.setFilePurpose(purpose);
        file.setStorageProvider(StoredFile.Provider.LOCAL_DISK);
        file.setStorageKey(key);
        file.setOriginalFileName(safeName.length() > 255 ? safeName.substring(safeName.length() - 255) : safeName);
        file.setContentType(contentType == null || contentType.isBlank() ? "application/octet-stream" : contentType);
        file.setSizeBytes(content.length);
        file.setSha256Checksum(sha256(content));
        file.setExpiresAt(expiresAt);
        return fileRepository.save(file);
    }

    /** Reads the file bytes; 404 when missing on disk. */
    @Override
    public byte[] read(StoredFile file) {
        try {
            return Files.readAllBytes(resolve(file.getStorageKey()));
        } catch (IOException e) {
            throw ApiException.notFound("tệp");
        }
    }

    /** Soft-deletes the record and removes the file from disk (failures are only logged). */
    @Override
    @Transactional
    public void delete(StoredFile file) {
        file.setDeletedAt(Instant.now());
        fileRepository.save(file);
        try {
            Files.deleteIfExists(resolve(file.getStorageKey()));
        } catch (IOException e) {
            log.warn("Could not delete {}: {}", file.getStorageKey(), e.getMessage());
        }
    }

    /** Hourly: removes temporary files (report outputs) past their expiry. */
    @Scheduled(cron = "0 17 * * * *")
    @Transactional
    public void purgeExpired() {
        fileRepository.findExpired(Instant.now()).forEach(this::delete);
    }

    /** Resolves a storage key under the root, rejecting path traversal. */
    private Path resolve(String key) {
        Path root = Path.of(properties.storage().localRoot()).toAbsolutePath().normalize();
        Path path = root.resolve(key).normalize();
        if (!path.startsWith(root)) {
            throw new IllegalArgumentException("Invalid storage key");
        }
        return path;
    }

    /** Hex SHA-256 of the content. */
    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
