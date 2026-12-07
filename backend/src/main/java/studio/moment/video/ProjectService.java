package studio.moment.video;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import studio.moment.common.ApiError;

@Service
class ProjectService {
    enum Kind { PROJECT, SHORTS }
    enum ShortsWorkflow { UPLOAD, LINK }
    record Project(UUID id, String title, Instant createdAt, Instant updatedAt) {}
    record Page(List<Project> items, boolean hasMore) {}

    private static final RowMapper<Project> PROJECT = (row, index) -> new Project(row.getObject("id", UUID.class),
            row.getString("title"), row.getTimestamp("created_at").toInstant(), row.getTimestamp("updated_at").toInstant());

    private final JdbcTemplate jdbc;
    private final QuotaService quota;

    ProjectService(JdbcTemplate jdbc, QuotaService quota) {
        this.jdbc = jdbc;
        this.quota = quota;
    }

    Page list(UUID owner, int page) {
        return list(owner, page, Kind.PROJECT);
    }

    Page list(UUID owner, int page, Kind kind) {
        return list(owner, page, kind, null);
    }

    Page list(UUID owner, int page, Kind kind, ShortsWorkflow workflow) {
        if (page < 0) throw ApiError.invalid("페이지 번호를 확인해 주세요.");
        var rows = jdbc.query("""
                select id, title, created_at, updated_at from tb_video_project where owner_id = ? and kind = ? and deleted_at is null
                and (?::text is null or coalesce(shorts_workflow, 'UPLOAD') = ?)
                order by updated_at desc, id limit 21 offset ?
                """, PROJECT, owner, kind.name(), workflow == null ? null : workflow.name(),
                workflow == null ? null : workflow.name(), (long) page * 20);
        return new Page(rows.size() > 20 ? rows.subList(0, 20) : rows, rows.size() > 20);
    }

    Project get(UUID owner, UUID id) {
        return get(owner, id, Kind.PROJECT);
    }

    Project get(UUID owner, UUID id, Kind kind) {
        return jdbc.query("""
                select id, title, created_at, updated_at from tb_video_project
                where id = ? and owner_id = ? and kind = ? and deleted_at is null
                """, PROJECT, id, owner, kind.name()).stream().findFirst()
                .orElseThrow(() -> new ApiError(404, "PROJECT_NOT_FOUND", "프로젝트를 찾을 수 없습니다."));
    }

    @Transactional
    public Project create(UUID owner, String title) {
        return create(owner, title, Kind.PROJECT);
    }

    @Transactional
    public Project create(UUID owner, String title, Kind kind) {
        return create(owner, title, kind, null);
    }

    @Transactional
    public Project create(UUID owner, String title, Kind kind, ShortsWorkflow workflow) {
        var policy = quota.lockPolicy(owner);
        if (kind == Kind.SHORTS && !policy.administratorExemption()) throw ApiError.forbidden();
        UUID id = UUID.randomUUID();
        return jdbc.queryForObject("""
                insert into tb_video_project(id, owner_id, title, kind, rights_confirmed_at, shorts_workflow)
                values (?, ?, ?, ?, case when ? then now() end, ?)
                returning id, title, created_at, updated_at
                """, PROJECT, id, owner, title.strip(), kind.name(), kind == Kind.SHORTS,
                workflow == null ? null : workflow.name());
    }

    ShortsWorkflow shortsWorkflow(UUID owner, UUID id) {
        var modes = jdbc.query("""
                select shorts_workflow from tb_video_project
                where id=? and owner_id=? and kind='SHORTS' and deleted_at is null
                """, (row, index) -> {
            var stored = row.getString(1);
            return stored == null ? null : ShortsWorkflow.valueOf(stored);
        }, id, owner);
        if (modes.isEmpty()) throw new ApiError(404, "PROJECT_NOT_FOUND", "프로젝트를 찾을 수 없습니다.");
        return modes.getFirst();
    }

    @Transactional
    public Project rename(UUID owner, UUID id, String title) {
        quota.lockPolicy(owner);
        get(owner, id);
        return jdbc.queryForObject("""
                update tb_video_project set title = ?, updated_at = now() where id = ?
                returning id, title, created_at, updated_at
                """, PROJECT, title.strip(), id);
    }

    void requireIdle(UUID id) {
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from tb_video_job where project_id = ? and status in ('QUEUED','RENDERING'))
                """, Boolean.class, id))) {
            throw new ApiError(409, "PROJECT_BUSY", "영상 생성 중에는 사진이나 프로젝트를 삭제·수정할 수 없습니다.");
        }
    }

    void touch(UUID id) {
        jdbc.update("update tb_video_project set updated_at = now() where id = ?", id);
    }

    @Transactional
    public void delete(UUID owner, UUID id) {
        delete(owner, id, Kind.PROJECT);
    }

    @Transactional
    public void delete(UUID owner, UUID id, Kind kind) {
        var policy = quota.lockPolicy(owner);
        if (kind == Kind.SHORTS && !policy.administratorExemption()) throw ApiError.forbidden();
        get(owner, id, kind);
        requireIdle(id);
        jdbc.update("update tb_video_project set deleted_at = now() where id = ?", id);
    }
}
