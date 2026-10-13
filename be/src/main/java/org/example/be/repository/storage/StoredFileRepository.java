package org.example.be.repository.storage;

import org.example.be.entity.storage.StoredFile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface StoredFileRepository extends JpaRepository<StoredFile, Long> {

    /** Non-deleted file by id. */
    Optional<StoredFile> findByIdAndDeletedAtIsNull(Long id);

    /** Non-deleted temporary files whose expiry has passed. */
    @Query("select f from StoredFile f where f.deletedAt is null and f.expiresAt is not null and f.expiresAt < :now")
    List<StoredFile> findExpired(Instant now);
}
