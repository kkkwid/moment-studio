package studio.moment.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import studio.moment.common.ApiError;
import studio.moment.admin.AdminAccess;
import studio.moment.admin.ServiceSettings;
import studio.moment.config.SecuritySettings;
import studio.moment.user.*;

@Service
public class AuthService {
    public record LoginView(String accessToken, AccountView user) {}
    record Issued(LoginView view, String refresh, Instant refreshExpiry) {}

    private final AccountRepository accounts;
    private final SessionStore sessions;
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwords;
    private final JwtTokens access;
    private final SecuritySettings settings;
    private final ServiceSettings service;
    private final SecureRandom random = new SecureRandom();
    private final String dummyHash;

    public AuthService(AccountRepository accounts, SessionStore sessions, JdbcTemplate jdbc,
                       PasswordEncoder passwords, JwtTokens access, SecuritySettings settings, ServiceSettings service) {
        this.accounts = accounts;
        this.sessions = sessions;
        this.jdbc = jdbc;
        this.passwords = passwords;
        this.access = access;
        this.settings = settings;
        this.service = service;
        this.dummyHash = passwords.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public AccountStatus signup(AuthRequests.Signup request) {
        service.requireRegistration();
        AccountInput.requirePassword(request.password());
        if (!request.password().equals(request.passwordConfirmation())) throw ApiError.invalid("비밀번호 확인이 일치하지 않습니다.");
        if (!AccountInput.TERMS_VERSION.equals(request.termsVersion())) throw ApiError.invalid("약관을 다시 확인해 주세요.");

        var login = AccountInput.canonical(request.loginId());
        var email = AccountInput.canonical(request.email());
        var now = Instant.now();
        var account = new Account(login, passwords.encode(request.password()), request.name().strip(), email, false, now);
        try {
            accounts.saveAndFlush(account);
        } catch (DataIntegrityViolationException error) {
            if (error.getMostSpecificCause() instanceof java.sql.SQLException sql && "23505".equals(sql.getSQLState())) {
                throw new ApiError(409, "ACCOUNT_EXISTS", "이미 등록된 아이디 또는 이메일입니다.");
            }
            throw error;
        }
        for (String agreement : new String[]{"TERMS", "PRIVACY"}) {
            jdbc.update("insert into tb_terms_agreement values (?, ?, ?, ?)",
                    account.id(), agreement, AccountInput.TERMS_VERSION, Timestamp.from(now));
        }
        return account.status();
    }

    @Transactional(noRollbackFor = ApiError.class)
    public Issued login(AuthRequests.Login request) {
        var account = accounts.lockByLogin(AccountInput.canonical(request.loginId())).orElse(null);
        boolean valid = AccountInput.validBcryptInput(request.password())
                && passwords.matches(request.password(), account == null ? dummyHash : account.passwordHash());
        if (!valid || account == null) {
            logLogin(account, "INVALID_CREDENTIALS");
            throw new ApiError(401, "INVALID_CREDENTIALS", "아이디 또는 비밀번호를 확인해 주세요.");
        }
        if (account.status() != AccountStatus.APPROVED) {
            logLogin(account, account.status().name());
            throw new ApiError(403, account.status().name(), switch (account.status()) {
                case PENDING -> "관리자 승인 대기 중입니다.";
                case REJECTED -> "가입 신청이 반려되었습니다.";
                case SUSPENDED -> "이용이 정지된 계정입니다.";
                case WITHDRAWN -> "탈퇴한 계정입니다.";
                default -> throw new IllegalStateException();
            });
        }
        var now = Instant.now();
        var expiry = now.plus(settings.refreshExpiration());
        var session = UUID.randomUUID();
        sessions.create(account.id(), session, now, expiry);
        account.noteLogin(now);
        logLogin(account, "SUCCESS");
        return issue(account, session, now, expiry);
    }

    @Transactional(noRollbackFor = ApiError.class)
    public Issued refresh(String raw) {
        String hash = hashToken(raw);
        var initial = sessions.grant(hash).orElseThrow(ApiError::unauthorized);
        var account = accounts.lockById(initial.userId()).orElseThrow(ApiError::unauthorized);
        var grant = sessions.grant(hash).orElseThrow(ApiError::unauthorized);
        var now = Instant.now();
        if (grant.revoked() || !grant.expiresAt().isAfter(now) || account.status() != AccountStatus.APPROVED) {
            throw ApiError.unauthorized();
        }
        if (grant.used()) {
            sessions.revoke(grant.sessionId(), now);
            throw ApiError.unauthorized();
        }
        sessions.consume(hash, now);
        return issue(account, grant.sessionId(), now, grant.expiresAt());
    }

    @Transactional
    public void logout(String raw) {
        if (raw == null || raw.length() != 43) return;
        sessions.grant(hashToken(raw)).ifPresent(grant -> {
            accounts.lockById(grant.userId()).orElseThrow(ApiError::unauthorized);
            sessions.revoke(grant.sessionId(), Instant.now());
        });
    }

    @Transactional
    public void changePassword(UUID userId, UUID sessionId, AuthRequests.PasswordChange request) {
        var account = accounts.lockById(userId).orElseThrow(ApiError::unauthorized);
        var now = Instant.now();
        if (account.status() != AccountStatus.APPROVED || !sessions.isActive(userId, sessionId, now)) {
            throw ApiError.unauthorized();
        }
        AccountInput.requirePassword(request.newPassword());
        if (!request.newPassword().equals(request.passwordConfirmation())) throw ApiError.invalid("비밀번호 확인이 일치하지 않습니다.");
        if (!AccountInput.validBcryptInput(request.currentPassword()) || !passwords.matches(request.currentPassword(), account.passwordHash())) {
            throw ApiError.invalid("현재 비밀번호를 확인해 주세요.");
        }
        if (request.currentPassword().equals(request.newPassword())) throw ApiError.invalid("새 비밀번호를 입력해 주세요.");
        account.changePassword(passwords.encode(request.newPassword()), now);
        sessions.revokeAll(userId, now);
    }

    @Transactional
    public void withdraw(UUID user, UUID session, AuthRequests.Withdrawal request) {
        AdminAccess.lockAccountChanges(jdbc);
        var account = accounts.lockById(user).orElseThrow(ApiError::unauthorized);
        var now = Instant.now();
        if (account.status() != AccountStatus.APPROVED || account.passwordChangeRequired() || !sessions.isActive(user, session, now)) {
            throw ApiError.unauthorized();
        }
        if (!AccountInput.validBcryptInput(request.currentPassword())
                || !passwords.matches(request.currentPassword(), account.passwordHash())) {
            throw ApiError.invalid("현재 비밀번호를 확인해 주세요.");
        }
        if (account.roles().contains(Role.ROLE_ADMIN) && accounts.countWithStatusAndRole(AccountStatus.APPROVED, Role.ROLE_ADMIN) <= 1) {
            throw new ApiError(409, "LAST_ADMIN", "마지막 활성 관리자 계정은 탈퇴할 수 없습니다.");
        }

        jdbc.update("""
                update tb_video_job j set status = 'CANCELLED', finished_at = now()
                from tb_video_project p where p.owner_id = ? and j.project_id = p.id
                  and j.status in ('QUEUED','RENDERING')
                """, user);
        jdbc.update("update tb_video_project set deleted_at = now() where owner_id = ? and deleted_at is null", user);
        account.withdraw(dummyHash, now);
        sessions.revokeAll(user, now);
        jdbc.update("""
                insert into tb_audit_log(actor_id, user_id, action, details, created_at)
                values (?, ?, 'ACCOUNT_WITHDRAWN', '', ?)
                """, user, user, Timestamp.from(now));
    }

    @Transactional(readOnly = true)
    public AccountView me(UUID id) {
        return accounts.findById(id).orElseThrow(ApiError::unauthorized).view();
    }

    private Issued issue(Account account, UUID sessionId, Instant now, Instant expiry) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String refresh = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        sessions.insertToken(sessionId, hashToken(refresh), now);
        return new Issued(new LoginView(access.issue(account, sessionId, now, expiry), account.view()), refresh, expiry);
    }

    private static String hashToken(String token) {
        if (token == null || token.length() != 43) throw ApiError.unauthorized();
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private void logLogin(Account account, String outcome) {
        jdbc.update("insert into tb_login_log(user_id, outcome, created_at) values (?, ?, ?)",
                account == null ? null : account.id(), outcome, Timestamp.from(Instant.now()));
    }
}
