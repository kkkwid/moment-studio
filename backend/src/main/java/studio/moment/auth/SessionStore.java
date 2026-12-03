package studio.moment.auth;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class SessionStore {
    private final JdbcTemplate jdbc;

    public SessionStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    record Grant(UUID userId, UUID sessionId, Instant expiresAt, boolean revoked, boolean used) {}

    void create(UUID userId, UUID sessionId, Instant now, Instant expires) {
        jdbc.update("insert into tb_auth_session values (?, ?, ?, ?, null)",
                sessionId, userId, Timestamp.from(now), Timestamp.from(expires));
    }

    void insertToken(UUID sessionId, String hash, Instant now) {
        jdbc.update("insert into tb_refresh_token values (?, ?, ?, null)", hash, sessionId, Timestamp.from(now));
    }

    Optional<Grant> grant(String hash) {
        List<Grant> grants = jdbc.query("""
                select s.user_id, s.session_id, s.expires_at, s.revoked_at, t.used_at
                from tb_refresh_token t join tb_auth_session s on s.session_id = t.session_id
                where t.token_hash = ?
                """, (rs, row) -> new Grant(rs.getObject("user_id", UUID.class), rs.getObject("session_id", UUID.class),
                rs.getTimestamp("expires_at").toInstant(), rs.getTimestamp("revoked_at") != null,
                rs.getTimestamp("used_at") != null), hash);
        return grants.stream().findFirst();
    }

    void consume(String hash, Instant now) {
        jdbc.update("update tb_refresh_token set used_at = ? where token_hash = ?", Timestamp.from(now), hash);
    }

    public boolean isActive(UUID userId, UUID sessionId, Instant now) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from tb_auth_session
                    where user_id = ? and session_id = ? and revoked_at is null and expires_at > ?)
                """, Boolean.class, userId, sessionId, Timestamp.from(now)));
    }

    void revoke(UUID sessionId, Instant now) {
        jdbc.update("update tb_auth_session set revoked_at = ? where session_id = ? and revoked_at is null",
                Timestamp.from(now), sessionId);
    }

    public void revokeAll(UUID userId, Instant now) {
        jdbc.update("update tb_auth_session set revoked_at = ? where user_id = ? and revoked_at is null",
                Timestamp.from(now), userId);
    }
}
