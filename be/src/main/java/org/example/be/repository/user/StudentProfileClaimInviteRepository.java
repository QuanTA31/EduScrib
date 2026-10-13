package org.example.be.repository.user;

import org.example.be.entity.user.StudentProfileClaimInvite;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface StudentProfileClaimInviteRepository extends JpaRepository<StudentProfileClaimInvite, Long> {

    /** Claim invite by the SHA-256 hash of its code. */
    Optional<StudentProfileClaimInvite> findByTokenHash(String tokenHash);
}
