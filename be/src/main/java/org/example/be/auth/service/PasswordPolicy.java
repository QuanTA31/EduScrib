package org.example.be.auth.service;

import org.example.be.exception.ApiException;

import java.util.Locale;
import java.util.Set;

/** NIST 800-63B style: length + deny-list, no forced complexity. */
public final class PasswordPolicy {

    private static final Set<String> COMMON_PASSWORDS = Set.of(
            "12345678", "123456789", "1234567890", "password", "password1", "11111111", "00000000",
            "qwerty123", "abc12345", "iloveyou", "matkhau123", "123123123", "88888888", "66666666");

    /** Static helper; not instantiable. */
    private PasswordPolicy() {
    }

    /** Rejects passwords shorter than 8 characters or found in the common-password list. */
    public static void validate(String password) {
        if (password == null || password.length() < 8) {
            throw ApiException.badRequest("Mật khẩu tối thiểu 8 ký tự");
        }
        if (COMMON_PASSWORDS.contains(password.toLowerCase(Locale.ROOT))) {
            throw ApiException.badRequest("Mật khẩu quá phổ biến, vui lòng chọn mật khẩu khác");
        }
    }
}
