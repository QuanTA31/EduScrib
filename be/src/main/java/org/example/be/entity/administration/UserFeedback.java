package org.example.be.entity.administration;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

import java.time.Instant;

@Getter
@Setter
@Entity
@Table(schema = "administration", name = "user_feedback")
public class UserFeedback extends BaseEntity {

    public enum Type { BUG_REPORT, FEATURE_REQUEST, QUESTION }

    public enum Status { NEW, IN_REVIEW, RESOLVED, WONT_FIX }

    @Column(name = "submitted_by_user_id", nullable = false)
    private Long submittedByUserId;

    @Enumerated(EnumType.STRING)
    @Column(name = "feedback_type", nullable = false, length = 20)
    private Type feedbackType;

    @Column(name = "feedback_title", nullable = false, length = 200)
    private String feedbackTitle;

    @Column(name = "feedback_content", nullable = false, columnDefinition = "text")
    private String feedbackContent;

    @Column(name = "page_url", length = 500)
    private String pageUrl;

    @Column(name = "browser_information", length = 500)
    private String browserInformation;

    @Enumerated(EnumType.STRING)
    @Column(name = "feedback_status", nullable = false, length = 20)
    private Status feedbackStatus = Status.NEW;

    @Column(name = "duplicate_of_feedback_id")
    private Long duplicateOfFeedbackId;

    @Column(name = "admin_internal_note", columnDefinition = "text")
    private String adminInternalNote;

    @Column(name = "resolved_at")
    private Instant resolvedAt;
}
