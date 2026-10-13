package org.example.be.repository.administration;

import org.example.be.entity.administration.PersonalDataDeletionRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PersonalDataDeletionRequestRepository extends JpaRepository<PersonalDataDeletionRequest, Long> {

    /** Requests of a user, newest first. */
    List<PersonalDataDeletionRequest> findByUserIdOrderByCreatedAtDesc(Long userId);

    /** Whether the user has a request in one of the statuses (one open request at a time). */
    boolean existsByUserIdAndRequestStatusIn(Long userId, Collection<PersonalDataDeletionRequest.Status> statuses);

    /** Requests in the given statuses, oldest first (handled in order). */
    List<PersonalDataDeletionRequest> findByRequestStatusInOrderByCreatedAtAsc(Collection<PersonalDataDeletionRequest.Status> statuses);

    /** A request of the given user (ownership check). */
    Optional<PersonalDataDeletionRequest> findByIdAndUserId(Long id, Long userId);
}
