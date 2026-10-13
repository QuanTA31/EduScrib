package org.example.be.auth.repository;

import org.example.be.auth.entity.UserTwoFactorSettings;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserTwoFactorSettingsRepository extends JpaRepository<UserTwoFactorSettings, Long> {

    /** Whether the user finished enabling 2FA. */
    default boolean isEnabled(Long userId) {
        return findById(userId).map(s -> s.getEnabledAt() != null).orElse(false);
    }
}
