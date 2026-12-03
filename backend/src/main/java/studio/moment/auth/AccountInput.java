package studio.moment.auth;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import studio.moment.common.ApiError;

public final class AccountInput {
    public static final String LOGIN_PATTERN = "[a-zA-Z0-9][a-zA-Z0-9_.-]{2,31}";
    public static final String TERMS_VERSION = "2026-12-03";
    private static final int MIN_PASSWORD_LENGTH = 8;

    private AccountInput() {}

    public static String canonical(String value) {
        return value.strip().toLowerCase(Locale.ROOT);
    }

    public static void requirePassword(String password) {
        if (password == null || password.isBlank() || password.codePointCount(0, password.length()) < MIN_PASSWORD_LENGTH
                || !validBcryptInput(password)) {
            throw ApiError.invalid("비밀번호는 " + MIN_PASSWORD_LENGTH + "자 이상, UTF-8 기준 72바이트 이하여야 합니다.");
        }
    }

    public static boolean validBcryptInput(String password) {
        return password.getBytes(StandardCharsets.UTF_8).length <= 72 && password.indexOf('\0') < 0;
    }
}
