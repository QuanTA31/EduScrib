package org.example.be.repository.assessment;

import org.example.be.entity.assessment.TestShareLink;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TestShareLinkRepository extends JpaRepository<TestShareLink, Long> {

    /** Active share link by the SHA-256 hash of its URL token. */
    Optional<TestShareLink> findByTokenHashAndRevokedAtIsNull(String tokenHash);

    /** Active share links of a test. */
    List<TestShareLink> findByTestIdAndRevokedAtIsNull(Long testId);
}
