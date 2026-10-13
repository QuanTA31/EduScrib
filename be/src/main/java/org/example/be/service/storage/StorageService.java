package org.example.be.service.storage;

import org.example.be.entity.storage.StoredFile;
import java.time.Instant;

/** File storage behind an interface: local disk now, S3/MinIO later without changing callers. */
public interface StorageService {

    /** Stores a file and its metadata; {@code expiresAt} marks temporary files for the hourly purge. */
    StoredFile store(Long ownerUserId, StoredFile.Purpose purpose, String originalFileName, String contentType,
                     byte[] content, Instant expiresAt);

    /** Reads the file content. */
    byte[] read(StoredFile file);

    /** Marks the row deleted and removes the bytes. */
    void delete(StoredFile file);
}
