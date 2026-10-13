package org.example.be.entity.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@Entity
@Table(schema = "identity", name = "teacher_profiles")
public class TeacherProfile {

    /** Same value as identity.users.id of the teacher. */
    @Id
    @Column(name = "user_id")
    private Long userId;

    @Column(name = "full_name", nullable = false, length = 150)
    private String fullName;

    @Column(name = "phone_number", length = 20)
    private String phoneNumber;

    @Column(name = "public_slug", nullable = false, length = 60)
    private String publicSlug;

    @Column(length = 200)
    private String headline;

    @Column(columnDefinition = "text")
    private String biography;

    @Column(name = "avatar_file_id")
    private Long avatarFileId;

    @Column(name = "cover_file_id")
    private Long coverFileId;

    /** "Thầy", "Cô", "ThS."... shown before the name on the public page. */
    @Column(length = 30)
    private String honorific;

    /** Short motto shown on the public page and printed on monthly reports. */
    @Column(length = 200)
    private String slogan;

    @Column(name = "years_of_experience")
    private Short yearsOfExperience;

    @Column(name = "facebook_url", length = 300)
    private String facebookUrl;

    @Column(name = "youtube_url", length = 300)
    private String youtubeUrl;

    @Column(name = "website_url", length = 300)
    private String websiteUrl;

    /** Colour palette of the public page: INDIGO, PURPLE, TERRACOTTA or MIDNIGHT. */
    @Column(name = "theme_color", nullable = false, length = 20)
    private String themeColor = "INDIGO";

    @Column(name = "is_profile_public", nullable = false)
    private boolean profilePublic;

    /**
     * Read-only cache of the bytes counted towards the storage quota, maintained by PlanQuotaService via SQL
     * (never written by JPA, so flushing this entity cannot overwrite a freshly refreshed value).
     */
    @Column(name = "storage_used_bytes", nullable = false, insertable = false, updatable = false)
    private long storageUsedBytes;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** Sets both timestamps when the profile is first saved. */
    @PrePersist
    void onCreate() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    /** Refreshes the update timestamp on every change. */
    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
