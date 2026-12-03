package studio.moment.video;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import studio.moment.common.ApiError;

@Service
class VideoFiles {
    static final int TICKET_MINUTES = 30;
    private static final String READY = """
            select p.owner_id from tb_video_output o join tb_video_job j on j.id = o.id
            join tb_video_project p on p.id = j.project_id
            where o.id = ? and o.deleted_at is null and o.expires_at > now() and p.deleted_at is null
              and (p.kind = 'PROJECT' or exists (
                  select 1 from tb_user_role r where r.user_id = p.owner_id and r.role_code = 'ROLE_ADMIN'
              ))
            """;

    private final JdbcTemplate jdbc;
    private final VideoStorage storage;
    private final QuotaService quota;
    private final SecureRandom random = new SecureRandom();

    VideoFiles(JdbcTemplate jdbc, VideoStorage storage, QuotaService quota) {
        this.jdbc = jdbc;
        this.storage = storage;
        this.quota = quota;
    }

    String issue(UUID owner, UUID session, UUID video) {
        ownedFile(owner, video);
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        jdbc.update("""
                insert into tb_video_ticket(token_hash, video_id, session_id, expires_at)
                values (?, ?, ?, now() + make_interval(mins => ?))
                """, hash(token), video, session, TICKET_MINUTES);
        return token;
    }

    Path forTicket(String token, UUID video) {
        return ownedFile(ticketOwner(token, video), video);
    }

    UUID ticketOwner(String token, UUID video) {
        if (token == null || token.length() != 43) throw ApiError.unauthorized();
        return jdbc.query("""
                select s.user_id from tb_video_ticket t join tb_auth_session s on s.session_id = t.session_id
                join tb_user u on u.user_id = s.user_id
                where t.token_hash = ? and t.video_id = ? and t.expires_at > now()
                    and s.revoked_at is null and s.expires_at > now()
                    and u.user_status = 'APPROVED' and not u.password_change_required
                """, (row, n) -> row.getObject(1, UUID.class), hash(token), video).stream().findFirst()
                .orElseThrow(ApiError::unauthorized);
    }

    Path ownedFile(UUID owner, UUID video) {
        var found = jdbc.query(READY + " and p.owner_id = ?", (row, n) -> row.getObject(1, UUID.class), video, owner);
        Path path = storage.output(video);
        if (found.isEmpty() || !Files.isRegularFile(path)) {
            throw new ApiError(404, "VIDEO_NOT_FOUND", "영상이 없거나 보관 기간이 지났습니다.");
        }
        return path;
    }

    @Transactional
    public void remove(UUID owner, UUID video) {
        quota.lockPolicy(owner);
        ownedFile(owner, video);
        jdbc.update("update tb_video_output set deleted_at = now() where id = ?", video);
    }

    @Scheduled(fixedDelay = 60_000)
    void purge() {
        jdbc.update("delete from tb_video_ticket where expires_at <= now()");
        var ids = jdbc.query("""
                select o.id from tb_video_output o join tb_video_job j on j.id = o.id
                join tb_video_project p on p.id = j.project_id where not o.file_deleted
                    and (o.deleted_at is not null or o.expires_at <= now() or p.deleted_at is not null)
                order by o.expires_at limit 200
                """, (row, n) -> row.getObject(1, UUID.class));
        for (UUID id : ids) {
            if (storage.discard(storage.output(id))) {
                jdbc.update("update tb_video_output set file_deleted = true where id = ?", id);
            }
        }
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }
}
