package studio.moment.auth;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import studio.moment.common.ApiError;
import studio.moment.config.SecuritySettings;
import studio.moment.user.*;

@RestController
@RequestMapping("/api/v1")
class AuthController {
    static final String REFRESH_COOKIE = "moment_refresh";
    private static final String COOKIE_PATH = "/api/v1/auth";
    private final AuthService auth;
    private final AccountRepository accounts;
    private final AuthRateLimit rate;
    private final SecuritySettings settings;

    AuthController(AuthService auth, AccountRepository accounts, AuthRateLimit rate, SecuritySettings settings) {
        this.auth = auth;
        this.accounts = accounts;
        this.rate = rate;
        this.settings = settings;
    }

    @GetMapping("/auth/csrf")
    Map<String, String> csrf(CsrfToken token) {
        return Map.of("csrfToken", token.getToken(), "termsVersion", AccountInput.TERMS_VERSION);
    }

    @GetMapping("/auth/availability")
    Map<String, Boolean> availability(@RequestParam String type, @RequestParam String value, HttpServletRequest request) {
        rate.check("availability", request.getRemoteAddr(), 30);
        String canonical = AccountInput.canonical(value);
        boolean available = switch (type) {
            case "loginId" -> {
                if (!canonical.matches(AccountInput.LOGIN_PATTERN)) throw ApiError.invalid("아이디 형식을 확인해 주세요.");
                yield !accounts.existsByLoginId(canonical);
            }
            case "email" -> {
                if (canonical.length() > 254 || !canonical.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")) {
                    throw ApiError.invalid("이메일 형식을 확인해 주세요.");
                }
                yield !accounts.existsByEmail(canonical);
            }
            default -> throw ApiError.invalid("중복 확인 항목을 선택해 주세요.");
        };
        return Map.of("available", available);
    }

    @PostMapping("/auth/signup")
    ResponseEntity<Map<String, String>> signup(@Valid @RequestBody AuthRequests.Signup input, HttpServletRequest request) {
        rate.check("signup", request.getRemoteAddr(), settings.signupRateLimit());
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("status", auth.signup(input).name(),
                "message", "회원가입이 완료되었습니다. 관리자 승인 이후 서비스를 이용하실 수 있습니다."));
    }

    @PostMapping("/auth/login")
    ResponseEntity<AuthService.LoginView> login(@Valid @RequestBody AuthRequests.Login input, HttpServletRequest request) {
        rate.check("login", request.getRemoteAddr(), settings.loginRateLimit());
        return issued(auth.login(input));
    }

    @PostMapping("/auth/refresh")
    ResponseEntity<AuthService.LoginView> refresh(@CookieValue(name = REFRESH_COOKIE, required = false) String token,
                                                  HttpServletRequest request) {
        rate.check("refresh", request.getRemoteAddr(), 120);
        try {
            return issued(auth.refresh(token));
        } catch (ApiError error) {
            return ResponseEntity.status(error.status()).header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO).toString()).build();
        }
    }

    @PostMapping("/auth/logout")
    ResponseEntity<Void> logout(@CookieValue(name = REFRESH_COOKIE, required = false) String token) {
        auth.logout(token);
        return clearCookie();
    }

    @GetMapping({"/auth/me", "/users/me"})
    AccountView me(@AuthenticationPrincipal Jwt jwt) {
        return auth.me(UUID.fromString(jwt.getSubject()));
    }

    @PatchMapping("/users/me/password")
    ResponseEntity<Void> password(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AuthRequests.PasswordChange input) {
        rate.check("password", jwt.getSubject(), 10);
        auth.changePassword(UUID.fromString(jwt.getSubject()), UUID.fromString(jwt.getClaimAsString("sid")), input);
        return clearCookie();
    }

    @PostMapping("/users/me/withdraw")
    ResponseEntity<Void> withdraw(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AuthRequests.Withdrawal input) {
        rate.check("withdraw", jwt.getSubject(), 10);
        auth.withdraw(UUID.fromString(jwt.getSubject()), UUID.fromString(jwt.getClaimAsString("sid")), input);
        return clearCookie();
    }

    private ResponseEntity<AuthService.LoginView> issued(AuthService.Issued issued) {
        var lifetime = Duration.between(Instant.now(), issued.refreshExpiry());
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE,
                cookie(issued.refresh(), lifetime.isNegative() ? Duration.ZERO : lifetime).toString()).body(issued.view());
    }

    private ResponseEntity<Void> clearCookie() {
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO).toString()).build();
    }

    private ResponseCookie cookie(String value, Duration lifetime) {
        return ResponseCookie.from(REFRESH_COOKIE, value).path(COOKIE_PATH).httpOnly(true)
                .secure(settings.cookieSecure()).sameSite(settings.cookieSameSite()).maxAge(lifetime).build();
    }
}
