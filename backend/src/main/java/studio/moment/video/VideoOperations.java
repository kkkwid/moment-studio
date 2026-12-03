package studio.moment.video;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import studio.moment.admin.AdminAccess;
import studio.moment.common.ApiError;

@Service
class VideoOperations {
    enum Status { QUEUED, RENDERING, COMPLETED, FAILED, CANCELLED }
    record Entry(UUID ownerId, String loginId, ProjectService.Kind kind, VideoJobs.Job job) {}
    record Page(List<Entry> items, boolean hasMore) {}

    private static final int PAGE_SIZE = 25;
    private static final String ROWS = """
            select j.*, p.owner_id, p.kind, u.login_id,
                case when o.deleted_at is null and o.expires_at > now() then o.expires_at end as expires_at
            from tb_video_job j join tb_video_project p on p.id = j.project_id
            join tb_user u on u.user_id = p.owner_id
            left join tb_video_output o on o.id = j.id
            where p.deleted_at is null
            """;

    private final JdbcTemplate jdbc;
    private final AdminAccess access;
    private final VideoJobs jobs;

    VideoOperations(JdbcTemplate jdbc, AdminAccess access, VideoJobs jobs) {
        this.jdbc = jdbc;
        this.access = access;
        this.jobs = jobs;
    }

    Page list(Status status, ProjectService.Kind kind, UUID owner, int page) {
        if (page < 0 || (long) page * PAGE_SIZE > Integer.MAX_VALUE) throw ApiError.invalid("페이지 번호를 확인해 주세요.");
        var items = jdbc.query(ROWS + """
                and (?::text is null or j.status = ?)
                and (?::text is null or p.kind = ?)
                and (?::uuid is null or p.owner_id = ?)
                order by j.created_at desc, j.id desc limit ? offset ?
                """, (row, index) -> new Entry(row.getObject("owner_id", UUID.class), row.getString("login_id"),
                ProjectService.Kind.valueOf(row.getString("kind")), VideoJobs.JOB.mapRow(row, index)),
                status == null ? null : status.name(), status == null ? null : status.name(),
                kind == null ? null : kind.name(), kind == null ? null : kind.name(),
                owner, owner, PAGE_SIZE + 1, page * PAGE_SIZE);
        return new Page(items.subList(0, Math.min(items.size(), PAGE_SIZE)), items.size() > PAGE_SIZE);
    }

    @Transactional
    public void cancel(AdminAccess.Actor actor, UUID id) {
        access.lock(actor);
        var target = target(id);
        if (jdbc.update("""
                update tb_video_job set status = 'CANCELLED', finished_at = now()
                where id = ? and status in ('QUEUED', 'RENDERING')
                """, id) == 0) {
            throw new ApiError(409, "JOB_NOT_ACTIVE", "대기 중이거나 생성 중인 작업만 취소할 수 있습니다.");
        }
        audit(actor, target, "VIDEO_JOB_CANCELLED", id.toString());
    }

    @Transactional
    public VideoJobs.Job retry(AdminAccess.Actor actor, UUID id) {
        access.lock(actor);
        var target = target(id);
        var retry = target.kind() == ProjectService.Kind.SHORTS
                ? jobs.retryShort(target.ownerId(), target.job().projectId(), id)
                : jobs.retry(target.ownerId(), id);
        audit(actor, target, "VIDEO_JOB_RETRIED", id + " → " + retry.id());
        return retry;
    }

    private Entry target(UUID id) {
        return jdbc.query(ROWS + " and j.id = ?", (row, index) ->
                new Entry(row.getObject("owner_id", UUID.class), row.getString("login_id"),
                        ProjectService.Kind.valueOf(row.getString("kind")), VideoJobs.JOB.mapRow(row, index)),
                id).stream().findFirst().orElseThrow(VideoJobs::jobMissing);
    }

    private void audit(AdminAccess.Actor actor, Entry target, String action, String details) {
        jdbc.update("""
                insert into tb_audit_log(actor_id, user_id, action, details, created_at) values (?, ?, ?, ?, now())
                """, actor.id(), target.ownerId(), action, details);
    }
}
