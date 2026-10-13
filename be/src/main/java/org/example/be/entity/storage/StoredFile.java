package org.example.be.entity.storage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

@Getter
@Setter
@Entity
@Table(schema = "platform", name = "stored_files")
public class StoredFile extends BaseEntity {

    public enum Purpose { TEACHER_AVATAR, TEACHER_COVER, MATERIAL, RECEIPT_PDF, REPORT_TEMPLATE, REPORT_OUTPUT, MONTHLY_REPORT_PDF, FEEDBACK_SCREENSHOT }

    public enum Provider { LOCAL_DISK, S3 }

    @Column(name = "owner_user_id", nullable = false)
    private Long ownerUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "file_purpose", nullable = false, length = 40)
    private Purpose filePurpose;

    @Enumerated(EnumType.STRING)
    @Column(name = "storage_provider", nullable = false, length = 20)
    private Provider storageProvider;

    @Column(name = "storage_key", nullable = false, unique = true, length = 500)
    private String storageKey;

    @Column(name = "original_file_name", nullable = false)
    private String originalFileName;

    @Column(name = "content_type", nullable = false, length = 150)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "sha256_checksum", length = 64)
    private String sha256Checksum;

    /** Temporary files (report outputs) are purged after this. */
    @Column(name = "expires_at")
    private Instant expiresAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;
}
