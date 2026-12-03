package studio.moment.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("moment.security")
public record SecuritySettings(
        @NotBlank String jwtSecret,
        @NotBlank String issuer,
        @NotBlank String audience,
        @NotNull Duration accessExpiration,
        @NotNull Duration refreshExpiration,
        boolean cookieSecure,
        @NotBlank String cookieSameSite,
        @Min(1) @Max(1000) int loginRateLimit,
        @Min(1) @Max(1000) int signupRateLimit,
        List<String> allowedOrigins) {

    @AssertTrue(message = "JWT key must be Base64-encoded and contain at least 32 bytes")
    public boolean isKeyStrong() {
        try {
            return jwtSecret != null && Base64.getDecoder().decode(jwtSecret).length >= 32;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }

    @AssertTrue(message = "Access duration must be positive and no longer than refresh duration")
    public boolean isTokenLifetimeValid() {
        return accessExpiration != null && refreshExpiration != null
                && accessExpiration.toSeconds() > 0 && refreshExpiration.compareTo(accessExpiration) >= 0;
    }

    @AssertTrue(message = "Cookie SameSite must be Strict or Lax")
    public boolean isSameSiteValid() {
        return "Strict".equals(cookieSameSite) || "Lax".equals(cookieSameSite);
    }

    @Override
    public String toString() {
        return "SecuritySettings[redacted]";
    }
}
