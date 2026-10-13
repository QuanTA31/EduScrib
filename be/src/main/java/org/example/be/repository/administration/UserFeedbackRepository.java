package org.example.be.repository.administration;

import org.example.be.entity.administration.UserFeedback;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;

public interface UserFeedbackRepository extends JpaRepository<UserFeedback, Long> {

    /** Feedback submitted by a user, newest first. */
    List<UserFeedback> findBySubmittedByUserIdOrderByCreatedAtDesc(Long userId);

    /** Counts a user's feedback submitted after the given time (daily limit). */
    long countBySubmittedByUserIdAndCreatedAtAfter(Long userId, Instant after);

    /** Counts feedback with the given status. */
    long countByFeedbackStatus(UserFeedback.Status status);

    /** All feedback optionally filtered by status and type, newest first; merged duplicates only when asked. */
    @Query("""
            select f from UserFeedback f
            where (:status is null or f.feedbackStatus = :status)
              and (:type is null or f.feedbackType = :type)
              and (:includeDuplicates = true or f.duplicateOfFeedbackId is null)
            order by f.createdAt desc
            """)
    List<UserFeedback> search(UserFeedback.Status status, UserFeedback.Type type, boolean includeDuplicates);

    /** Feedback merged into the given one. */
    List<UserFeedback> findByDuplicateOfFeedbackId(Long feedbackId);
}
