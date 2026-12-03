package studio.moment.video;

import com.fasterxml.jackson.databind.ObjectMapper;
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
    record Job(UUID id, UUID projectId, String status, int seconds, int durationMs, Aspect aspect, Instant createdAt,
               Instant startedAt, Instant finishedAt, String errorCode, int processedPhotos, int totalPhotos,
               Instant expiresAt) {}
    record Usage(long storageBytes, long dailyRenders, long monthlyRenders) {}

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final RowMapper<Job> JOB = (r, n) -> new Job(r.getObject("id", UUID.class),
            r.getObject("project_id", UUID.class), r.getString("status"), r.getInt("seconds"),
            r.getObject("duration_ms") == null ? r.getInt("seconds") * 1000 : r.getInt("duration_ms"), Aspect.valueOf(r.getString("aspect")),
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
    private final EditPlans plans;
    private final ObjectMapper json;

    VideoJobs(JdbcTemplate jdbc, ProjectService projects, QuotaService quota, MediaService media, ResourceGuard guard, EditPlans plans, ObjectMapper json) {
        this.jdbc = jdbc;
        this.projects = projects;
        this.quota = quota;
        this.media = media;
        this.guard = guard;
        this.plans = plans;
        this.json = json;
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
        return enqueue(owner, project, request, null, policy);
    }

    @Transactional
    public Job enqueueEdited(UUID owner, UUID project, long revision) {
        var policy = quota.lockPolicy(owner);
        projects.get(owner, project);
        projects.requireIdle(project);
        var plan = plans.requireRevision(project, revision);
        return enqueue(owner, project, planRequest(plan), plan, policy);
    }

    @Transactional
    public Job retry(UUID owner, UUID id) {
        var policy = quota.lockPolicy(owner);
        var previous = get(owner, id);
        if (!List.of("FAILED", "CANCELLED").contains(previous.status())) {
            throw new ApiError(409, "JOB_NOT_RETRYABLE", "실패하거나 취소된 작업만 다시 시작할 수 있습니다.");
        }
        projects.requireIdle(previous.projectId());
        var document = jdbc.queryForObject("select edit_snapshot::text from tb_video_job where id = ?", String.class, id);
        var plan = document == null ? null : EditPlan.decode(json, document);
        return enqueue(owner, previous.projectId(), new Request(previous.seconds(), previous.aspect()), plan, policy);
    }

    private static Request planRequest(EditPlan plan) {
        return new Request((plan.durationMs() + 999) / 1000, plan.aspect());
    }

    private Job enqueue(UUID owner, UUID project, Request request, EditPlan plan, QuotaService.Policy policy) {
        var usage = media.projectUsage(project);
        if (plan == null && usage.videoCount() > 0) {
            throw ApiError.invalid("동영상이 있는 프로젝트는 장면 편집으로 생성해 주세요.");
        }
        if (usage.count() == 0) throw ApiError.invalid("사진이나 동영상을 한 개 이상 등록해 주세요.");
        if (plan == null && request.seconds() * 25L < usage.count()) {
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
        if (plan != null) plan.validateSources(plans.sources(project));
        guard.requireDisk(plan == null ? PhotoRenderer.reserve(request.seconds(), usage.count()) : EditRenderer.reserve(plan));
        jdbc.execute("select pg_advisory_xact_lock(73610430)");
        Long pending = jdbc.queryForObject("select count(*) from tb_video_job where status in ('QUEUED','RENDERING')", Long.class);
        if (pending >= 20) throw new ApiError(429, "RENDER_QUEUE_FULL", "영상 생성 대기열이 가득 찼습니다.");
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into tb_video_job(id, project_id, status, seconds, aspect, total_photos, edit_snapshot, duration_ms)
                values (?, ?, 'QUEUED', ?, ?, ?, cast(? as jsonb), ?)
                """, id, project, request.seconds(), request.aspect().name(),
                plan == null ? usage.count() : plan.scenes().size(), plan == null ? null : plan.encode(json),
                plan == null ? null : plan.durationMs());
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
