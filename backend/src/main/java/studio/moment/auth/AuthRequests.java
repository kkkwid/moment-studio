package studio.moment.auth;

import jakarta.validation.constraints.*;

public final class AuthRequests {
    private AuthRequests() {}

    public record Signup(
            @NotBlank @Pattern(regexp = AccountInput.LOGIN_PATTERN) String loginId,
            @NotBlank @Size(max = 72) String password,
            @NotBlank @Size(max = 72) String passwordConfirmation,
            @NotBlank @Size(max = 80) String name,
            @NotBlank @Email @Size(max = 254) String email,
            @AssertTrue boolean termsAccepted,
            @AssertTrue boolean privacyAccepted,
            @NotBlank @Size(max = 32) String termsVersion) {}

    public record Login(@NotBlank @Size(max = 32) String loginId,
                        @NotBlank @Size(max = 72) String password) {}

    public record Withdrawal(@NotBlank @Size(max = 72) String currentPassword) {}

    public record PasswordChange(@NotBlank @Size(max = 72) String currentPassword,
                                 @NotBlank @Size(max = 72) String newPassword,
                                 @NotBlank @Size(max = 72) String passwordConfirmation) {}
}
