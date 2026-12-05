package studio.moment.admin;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import studio.moment.common.ApiError;

@Service
public class ServiceSettings {
    record Settings(@NotNull Boolean registrationOpen, @NotNull Boolean videoPaused,
                    @Min(1) @Max(168) Integer retentionHours,
                    @NotNull @Min(0) @Max(10_000_000) Long monthlyAiBudgetKrw,
                    @NotNull @Size(max = 500) String notice) {}
    record AiUsage(long requests, long reservedKrw, long inputTokens, long outputTokens) {}
    record View(Settings settings, int defaultRetentionHours, AiUsage monthlyAiUsage) {}
    public record Availability(boolean registrationOpen, boolean videoPaused, String notice) {}

    private final JdbcTemplate jdbc;
    private final AdminAccess access;
    private final int defaultRetentionHours;

    ServiceSettings(JdbcTemplate jdbc, AdminAccess access,
                    @Value("${moment.video.retention-hours}") int defaultRetentionHours) {
        this.jdbc = jdbc;
        this.access = access;
        this.defaultRetentionHours = defaultRetentionHours;
    }

    View view() {
        var settings = jdbc.queryForObject("select * from tb_service_settings where id", (row, index) ->
                new Settings(row.getBoolean("registration_open"), row.getBoolean("video_paused"),
                        row.getObject("retention_hours", Integer.class), row.getLong("monthly_ai_budget_krw"),
                        row.getString("notice")));
        var usage = jdbc.queryForObject("""
                select count(*), coalesce(sum(reserved_krw), 0),
                       coalesce(sum(input_tokens), 0), coalesce(sum(output_tokens), 0)
                from tb_ai_edit_reservation
                where period = date_trunc('month', now() at time zone 'Asia/Seoul')::date
                """, (row, index) -> new AiUsage(row.getLong(1), row.getLong(2), row.getLong(3), row.getLong(4)));
        return new View(settings, defaultRetentionHours, usage);
    }

    @Transactional
    public View update(AdminAccess.Actor actor, Settings input) {
        access.lock(actor);
        jdbc.update("""
                update tb_service_settings set registration_open = ?, video_paused = ?, retention_hours = ?,
                    monthly_ai_budget_krw = ?, notice = ? where id
                """, input.registrationOpen(), input.videoPaused(), input.retentionHours(), input.monthlyAiBudgetKrw(), input.notice().strip());
        jdbc.update("""
                insert into tb_audit_log(actor_id, user_id, action, details, created_at)
                values (?, ?, 'SERVICE_SETTINGS_CHANGED', '', now())
                """, actor.id(), actor.id());
        return view();
    }

    public Availability availability() {
        return jdbc.queryForObject("select registration_open, video_paused, notice from tb_service_settings where id",
                (row, index) -> new Availability(row.getBoolean(1), row.getBoolean(2), row.getString(3)));
    }

    public void requireRegistration() {
        if (!availability().registrationOpen()) {
            throw new ApiError(503, "REGISTRATION_PAUSED", "현재 신규 회원가입을 받지 않습니다.");
        }
    }

    public void requireVideoIntake() {
        if (availability().videoPaused()) {
            throw new ApiError(503, "VIDEO_INTAKE_PAUSED", "영상 작업 점검 중입니다. 잠시 후 다시 시도해 주세요.");
        }
    }

    public int retentionHours() {
        Integer hours = jdbc.queryForObject("select retention_hours from tb_service_settings where id", Integer.class);
        return hours == null ? defaultRetentionHours : hours;
    }
}
