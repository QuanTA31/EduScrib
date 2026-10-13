package org.example.be.repository.administration;

import org.example.be.entity.administration.UserFeedbackReply;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface UserFeedbackReplyRepository extends JpaRepository<UserFeedbackReply, Long> {

    /** Replies of the given feedback items in chronological order. */
    List<UserFeedbackReply> findByFeedbackIdInOrderByCreatedAt(Collection<Long> feedbackIds);
}
