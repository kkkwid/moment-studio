package studio.moment.video;

import jakarta.validation.constraints.Positive;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import studio.moment.common.ApiError;
import studio.moment.admin.AdminAccess;
import studio.moment.user.AccountRepository;
import studio.moment.user.AccountStatus;
import studio.moment.user.Role;

@Service
class QuotaService {
    private static final String COLUMNS = """
            max_files, max_upload_bytes, max_duration_seconds, daily_renders, monthly_renders, max_storage_bytes
            """;
    record Limits(@Positive Integer maxFiles, @Positive Long maxUploadBytes, @Positive Integer maxDurationSeconds,
                  @Positive Integer dailyRenders, @Positive Integer monthlyRenders, @Positive Long maxStorageBytes) {
        private static Limits read(ResultSet row) throws SQLException {
            return new Limits(row.getObject("max_files", Integer.class), row.getObject("max_upload_bytes", Long.class),
                    row.getObject("max_duration_seconds", Integer.class), row.getObject("daily_renders", Integer.class),
                    row.getObject("monthly_renders", Integer.class), row.getObject("max_storage_bytes", Long.class));
        }

        Limits withDefaults(Limits defaults) {
            return new Limits(maxFiles == null ? defaults.maxFiles : maxFiles,
                    maxUploadBytes == null ? defaults.maxUploadBytes : maxUploadBytes,
                    maxDurationSeconds == null ? defaults.maxDurationSeconds : maxDurationSeconds,
                    dailyRenders == null ? defaults.dailyRenders : dailyRenders,
                    monthlyRenders == null ? defaults.monthlyRenders : monthlyRenders,
                    maxStorageBytes == null ? defaults.maxStorageBytes : maxStorageBytes);
        }
    }

    record Policy(boolean administratorExemption, Limits limits) {}

    private final JdbcTemplate jdbc;
    private final AccountRepository accounts;
    private final AdminAccess access;

    QuotaService(JdbcTemplate jdbc, AccountRepository accounts, AdminAccess access) {
        this.jdbc = jdbc;
        this.accounts = accounts;
        this.access = access;
    }

    @Transactional(readOnly = true)
    public Policy policy(UUID user) {
        var account = accounts.findById(user).orElseThrow(ApiError::unauthorized);
        return resolve(user, account.roles().contains(Role.ROLE_ADMIN));
    }

    // Call within the mutation transaction to serialize quotas and changes to the account.
    Policy lockPolicy(UUID user) {
        var account = accounts.lockById(user).orElseThrow(ApiError::unauthorized);
        if (account.status() != AccountStatus.APPROVED) throw ApiError.unauthorized();
        return resolve(user, account.roles().contains(Role.ROLE_ADMIN));
    }

    private Policy resolve(UUID user, boolean admin) {
        return new Policy(admin, admin ? null : overrides(user).withDefaults(defaults()));
    }

    Limits defaults() {
        return jdbc.queryForObject("select " + COLUMNS + " from tb_video_policy", (row, n) -> Limits.read(row));
    }

    Limits overrides(UUID user) {
        return jdbc.query("select " + COLUMNS + " from tb_video_quota where user_id = ?",
                        (row, n) -> Limits.read(row), user).stream().findFirst()
                .orElse(new Limits(null, null, null, null, null, null));
    }

    @Transactional
    public Limits setOverrides(AdminAccess.Actor actor, UUID user, Limits limits) {
        access.lock(actor);
        accounts.lockById(user).orElseThrow(() -> new ApiError(404, "USER_NOT_FOUND", "회원을 찾을 수 없습니다."));
        jdbc.update("""
                insert into tb_video_quota(user_id, max_files, max_upload_bytes, max_duration_seconds,
                    daily_renders, monthly_renders, max_storage_bytes)
                values (?, ?, ?, ?, ?, ?, ?)
                on conflict (user_id) do update set max_files = excluded.max_files,
                    max_upload_bytes = excluded.max_upload_bytes, max_duration_seconds = excluded.max_duration_seconds,
                    daily_renders = excluded.daily_renders, monthly_renders = excluded.monthly_renders,
                    max_storage_bytes = excluded.max_storage_bytes
                """, user, limits.maxFiles(), limits.maxUploadBytes(), limits.maxDurationSeconds(),
                limits.dailyRenders(), limits.monthlyRenders(), limits.maxStorageBytes());
        recordChange(actor.id(), user, "MEMBER_VIDEO_POLICY_CHANGED");
        return limits;
    }

    @Transactional
    public Limits setDefaults(AdminAccess.Actor actor, Limits limits) {
        access.lock(actor);
        if (limits.maxFiles() == null || limits.maxUploadBytes() == null || limits.maxDurationSeconds() == null
                || limits.dailyRenders() == null || limits.monthlyRenders() == null || limits.maxStorageBytes() == null) {
            throw ApiError.invalid("기본 이용 정책의 모든 한도를 입력해 주세요.");
        }
        jdbc.update("""
                update tb_video_policy set max_files = ?, max_upload_bytes = ?, max_duration_seconds = ?,
                    daily_renders = ?, monthly_renders = ?, max_storage_bytes = ?
                """, limits.maxFiles(), limits.maxUploadBytes(), limits.maxDurationSeconds(),
                limits.dailyRenders(), limits.monthlyRenders(), limits.maxStorageBytes());
        recordChange(actor.id(), actor.id(), "VIDEO_POLICY_CHANGED");
        return limits;
    }
    private void recordChange(UUID actor, UUID user, String action) {
        jdbc.update("""
                insert into tb_audit_log(actor_id, user_id, action, details, created_at)
                values (?, ?, ?, '', now())
                """, actor, user, action);
    }
}
