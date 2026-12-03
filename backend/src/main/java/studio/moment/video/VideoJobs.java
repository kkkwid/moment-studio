package studio.moment.video;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import studio.moment.common.ApiError;

@Service
class VideoJobs {
    enum Aspect {
        LANDSCAPE(1280, 720), PORTRAIT(720, 1280), SQUARE(720, 720);
        final int width;
        final int height;
        Aspect(int width, int height) { this.width = width; this.height = height; }
    }
    record Request(@Min(1) @Max(ResourceGuard.MAX_RENDER_SECONDS) int seconds, @NotNull Aspect aspect) {}
    record Job(UUID id, UUID projectId, String status, int seconds, Aspect aspect, Instant createdAt,
               Instant startedAt, Instant finishedAt, String errorCode, int processedPhotos, int totalPhotos,
               Instant expiresAt) {}
    record Usage(long storageBytes, long dailyRenders, long monthlyRenders) {}

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final RowMapper<Job> JOB = (r, n) -> new Job(r.getObject("id", UUID.class),
            r.getObject("project_id", UUID.class), r.getString("status"), r.getInt("seconds"), Aspect.valueOf(r.getString("aspect")),
            time(r.getTimestamp("created_at")), time(r.getTimestamp("started_at")), time(r.getTimestamp("finished_at")),
            r.getString("error_code"), r.getInt("processed_photos"), r.getInt("total_photos"), time(r.getTimestamp("expires_at")));
    private static final String ROWS = """
            select j.*, case when o.deleted_at is null and o.expires_at > now() then o.expires_at end as expires_at
            from tb_video_job j join tb_video_project p on p.id = j.project_id
            left join tb_video_output o on o.id = j.id
            where p.owner_id = ? and p.deleted_at is null
            """;

    private final JdbcTemplate jdbc;
    private final ProjectService projects;
    private final QuotaService quota;
    private final MediaService media;
    private final ResourceGuard guard;

    VideoJobs(JdbcTemplate jdbc, ProjectService projects, QuotaService quota, MediaService media, ResourceGuard guard) {
        this.jdbc = jdbc;
        this.projects = projects;
        this.quota = quota;
        this.media = media;
        this.guard = guard;
    }

    List<Job> list(UUID owner, UUID project) {
        projects.get(owner, project);
        return jdbc.query(ROWS + " and j.project_id = ? order by j.created_at desc, j.id limit 30", JOB, owner, project);
    }

    Job get(UUID owner, UUID id) {
        return jdbc.query(ROWS + " and j.id = ?", JOB, owner, id).stream().findFirst()
                .orElseThrow(() -> new ApiError(404, "JOB_NOT_FOUND", "영상 생성 작업을 찾을 수 없습니다."));
    }

    @Transactional
    public Job enqueue(UUID owner, UUID project, Request request) {
        var policy = quota.lockPolicy(owner);
        projects.get(owner, project);
        projects.requireIdle(project);
        var usage = media.projectUsage(project);
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from tb_project_photo where project_id = ? and expires_at > now()
                    and removed_at is null and duration_ms is not null)
                """, Boolean.class, project))) {
            throw ApiError.invalid("동영상이 있는 프로젝트는 장면 편집으로 생성해 주세요.");
        }
        if (usage.count() == 0) throw ApiError.invalid("사진을 한 장 이상 등록해 주세요.");
        if (request.seconds() * 25L < usage.count()) {
            throw ApiError.invalid("모든 사진이 표시되도록 영상 길이를 늘려 주세요.");
        }
        if (!policy.administratorExemption()) {
            var limits = policy.limits();
            if (request.seconds() > limits.maxDurationSeconds()) {
                throw MediaService.limit("VIDEO_DURATION_LIMIT", "영상 길이 한도를 초과했습니다.");
            }
            if (usage.count() > limits.maxFiles() || usage.bytes() > limits.maxUploadBytes()) {
                throw MediaService.limit("PROJECT_MEDIA_LIMIT", "현재 이용 정책에 맞게 프로젝트 사진을 줄여 주세요.");
            }
            var consumption = usage(owner);
            if (consumption.dailyRenders() >= limits.dailyRenders() || consumption.monthlyRenders() >= limits.monthlyRenders()) {
                throw MediaService.limit("VIDEO_RENDER_LIMIT", "일일 또는 월간 영상 생성 한도를 초과했습니다.");
            }
            if (consumption.storageBytes() >= limits.maxStorageBytes()) {
                throw MediaService.limit("ACCOUNT_STORAGE_LIMIT", "계정 저장 공간 한도를 초과했습니다.");
            }
        }
        guard.requireDisk(PhotoRenderer.reserve(request.seconds(), usage.count()));
        jdbc.execute("select pg_advisory_xact_lock(73610430)");
        Long pending = jdbc.queryForObject("select count(*) from tb_video_job where status in ('QUEUED','RENDERING')", Long.class);
        if (pending >= 20) throw new ApiError(429, "RENDER_QUEUE_FULL", "영상 생성 대기열이 가득 찼습니다.");
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into tb_video_job(id, project_id, status, seconds, aspect, total_photos)
                values (?, ?, 'QUEUED', ?, ?, ?)
                """, id, project, request.seconds(), request.aspect().name(), usage.count());
        projects.touch(project);
        return get(owner, id);
    }

    @Transactional
    public void cancel(UUID owner, UUID id) {
        quota.lockPolicy(owner);
        get(owner, id);
        int changed = jdbc.update("""
                update tb_video_job set status = 'CANCELLED', finished_at = now()
                where id = ? and status = 'QUEUED'
                """, id);
        if (changed == 0) throw new ApiError(409, "JOB_NOT_QUEUED", "대기 중인 작업만 취소할 수 있습니다.");
    }

    Usage usage(UUID owner) {
        var today = Instant.now().atZone(SEOUL).toLocalDate();
        var day = Timestamp.from(today.atStartOfDay(SEOUL).toInstant());
        var month = Timestamp.from(today.withDayOfMonth(1).atStartOfDay(SEOUL).toInstant());
        var photoAndVideoBytes = media.ownerBytes(owner);
        return jdbc.queryForObject("""
                select count(*) filter (where j.created_at >= ?), count(*) from tb_video_job j
                join tb_video_project p on p.id = j.project_id
                where p.owner_id = ? and j.created_at >= ? and j.status in ('QUEUED','RENDERING','COMPLETED')
                """, (r, n) -> new Usage(photoAndVideoBytes, r.getLong(1), r.getLong(2)), day, owner, month);
    }

    private static Instant time(Timestamp timestamp) { return timestamp == null ? null : timestamp.toInstant(); }
}
