package studio.moment.admin;

import java.time.Instant;
import java.util.UUID;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import studio.moment.auth.SessionStore;
import studio.moment.common.ApiError;
import studio.moment.user.Account;
import studio.moment.user.AccountRepository;
import studio.moment.user.AccountStatus;
import studio.moment.user.Role;
import org.springframework.jdbc.core.JdbcTemplate;

@Service
public class AdminAccess {
    public record Actor(UUID id, UUID session) {
        public static Actor from(Jwt token) {
            return new Actor(UUID.fromString(token.getSubject()), UUID.fromString(token.getClaimAsString("sid")));
        }
    }

    private final AccountRepository accounts;
    private final SessionStore sessions;
    private final JdbcTemplate jdbc;

    AdminAccess(AccountRepository accounts, SessionStore sessions, JdbcTemplate jdbc) {
        this.accounts = accounts;
        this.sessions = sessions;
        this.jdbc = jdbc;
    }

    public static void lockAccountChanges(JdbcTemplate jdbc) {
        jdbc.execute("select pg_advisory_xact_lock(73610429)");
    }

    public Account lock(Actor actor) {
        lockAccountChanges(jdbc);
        var account = accounts.lockById(actor.id()).orElseThrow(ApiError::forbidden);
        if (!account.roles().contains(Role.ROLE_ADMIN) || account.status() != AccountStatus.APPROVED
                || account.passwordChangeRequired() || !sessions.isActive(actor.id(), actor.session(), Instant.now())) {
            throw ApiError.forbidden();
        }
        return account;
    }
}
