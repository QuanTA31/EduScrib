package org.example.be.auth.security;

import org.example.be.auth.entity.UserRole;
import org.example.be.exception.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Principal stored in the SecurityContext; the only trusted source of the caller's id/role. */
public record AuthenticatedUser(Long userId, UserRole role) {

    /** The signed-in principal; 401 when the request is anonymous. */
    public static AuthenticatedUser current() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthenticatedUser user)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Vui lòng đăng nhập");
        }
        return user;
    }

    /** Id of the signed-in user. */
    public static Long currentUserId() {
        return current().userId();
    }
}
