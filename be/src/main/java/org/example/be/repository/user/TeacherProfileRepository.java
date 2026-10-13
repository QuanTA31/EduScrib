package org.example.be.repository.user;

import org.example.be.entity.user.TeacherProfile;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TeacherProfileRepository extends JpaRepository<TeacherProfile, Long> {

    /** Whether a public portfolio slug is already taken. */
    boolean existsByPublicSlug(String publicSlug);
}
