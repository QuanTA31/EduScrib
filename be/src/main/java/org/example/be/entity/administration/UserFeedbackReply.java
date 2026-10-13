package org.example.be.entity.administration;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.example.be.entity.BaseEntity;

@Getter
@Setter
@Entity
@Table(schema = "administration", name = "user_feedback_replies")
public class UserFeedbackReply extends BaseEntity {

    @Column(name = "feedback_id", nullable = false)
    private Long feedbackId;

    @Column(name = "author_user_id", nullable = false)
    private Long authorUserId;

    @Column(name = "reply_content", nullable = false, columnDefinition = "text")
    private String replyContent;
}
