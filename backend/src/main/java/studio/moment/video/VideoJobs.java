package studio.moment.video;

import com.fasterxml.jackson.databind.ObjectMapper;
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
import studio.moment.admin.ServiceSettings;

@Service
class VideoJobs {
    enum Aspect {
        LANDSCAPE(1280, 720), PORTRAIT(720, 1280), SQUARE(720, 720), SOCIAL(720, 900);
        final int width;
        final int height;
        Aspect(int width, int height) { this.width = width; this.height = height; }
    }
    private record Request(int seconds, Aspect aspect) {}
    record Job(UUID id, UUID projectId, String status, int seconds, int durationMs, Aspect aspect, Instant createdAt,
               Instant startedAt, Instant finishedAt, String errorCode, int processedPhotos, int totalPhotos,
               Instant expiresAt) {}
    record RenderEstimate(int durationMs, boolean capped) {}
    record Usage(long storageBytes, long dailyRenders, long monthlyRenders) {}

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    static final RowMapper<Job> JOB = (r, n) -> new Job(r.getObject("id", UUID.class),
            r.getObject("project_id", UUID.class), r.getString("status"), r.getInt("seconds"),
            r.getObject("duration_ms") == null ? r.getInt("seconds") * 1000 : r.getInt("duration_ms"), Aspect.valueOf(r.getString("aspect")),
            time(r.getTimestamp("created_at")), time(r.getTimestamp("started_at")), time(r.getTimestamp("finished_at")),
            r.getString("error_code"), r.getInt("processed_photos"), r.getInt("total_photos"), time(r.getTimestamp("expires_at")));
    private static final String ROWS = """
            select j.*, case when o.deleted_at is null and o.expires_at > now() then o.expires_at end as expires_at
            from tb_video_job j join tb_video_project p on p.id = j.project_id
            left join tb_video_output o on o.id = j.id
            where p.owner_id = ? and p.kind = ? and p.deleted_at is null
            """;

    private final JdbcTemplate jdbc;
    private final ServiceSettings service;
    private final ProjectService projects;
    private final QuotaService quota;
    private final MediaService media;
    private final ResourceGuard guard;
    private final EditPlans plans;
    private final ObjectMapper json;

    VideoJobs(JdbcTemplate jdbc, ProjectService projects, QuotaService quota, MediaService media, ResourceGuard guard, EditPlans plans, ObjectMapper json, ServiceSettings service) {
        this.jdbc = jdbc;
        this.service = service;
        this.projects = projects;
        this.quota = quota;
        this.media = media;
        this.guard = guard;
        this.plans = plans;
        this.json = json;
    }

    List<Job> list(UUID owner, UUID project) {
        return list(owner, project, ProjectService.Kind.PROJECT);
    }

    List<Job> list(UUID owner, UUID project, ProjectService.Kind kind) {
        projects.get(owner, project, kind);
        return jdbc.query(ROWS + " and j.project_id = ? order by j.created_at desc, j.id limit ?",
                JOB, owner, kind.name(), project, kind == ProjectService.Kind.SHORTS ? 100 : 30);
    }

    Job get(UUID owner, UUID id) {
        return get(owner, id, ProjectService.Kind.PROJECT);
    }

    Job get(UUID owner, UUID id, ProjectService.Kind kind) {
        return jdbc.query(ROWS + " and j.id = ?", JOB, owner, kind.name(), id).stream().findFirst()
                .orElseThrow(VideoJobs::jobMissing);
    }

    RenderEstimate estimate(UUID owner, UUID project) {
        projects.get(owner, project);
        return estimate(plans.sources(project), quota.policy(owner));
    }

    private static RenderEstimate estimate(List<EditPlan.Source> sources, QuotaService.Policy policy) {
        int maximum = policy.administratorExemption() ? ResourceGuard.MAX_RENDER_SECONDS
                : Math.min(ResourceGuard.MAX_RENDER_SECONDS, policy.limits().maxDurationSeconds());
        int preferred = sources.stream().mapToInt(AutomaticDuration::preferred).sum();
        int target = Math.min(maximum * 10, preferred);
        if (target < sources.size()) throw ApiError.invalid("현재 길이 한도에 맞게 원본 수를 줄여 주세요.");
        return new RenderEstimate(target * 100, target < preferred);
    }

    @Transactional
    public Job enqueue(UUID owner, UUID project, Aspect aspect) {
        var policy = quota.lockPolicy(owner);
        projects.get(owner, project);
        projects.requireIdle(project);

        var sources = plans.sources(project);
        int target = estimate(sources, policy).durationMs() / 100;
        int[] lengths = AutomaticDuration.distribute(sources, target);
        var scenes = new java.util.ArrayList<EditPlan.Scene>();
        for (int i = 0; i < sources.size(); i++) {
            scenes.add(new EditPlan.Scene(sources.get(i).id(), 0, lengths[i], "",
                    EditPlan.Tone.ORIGINAL, EditPlan.Motion.STILL, EditPlan.Transition.CUT));
        }
        var plan = new EditPlan(aspect, EditPlan.Quality.FHD, EditPlan.Fit.FIT, EditPlan.Music.NONE, 0, 100, scenes);
        return enqueue(owner, project, planRequest(plan), plan, policy);
    }

    @Transactional
    public Job enqueueEdited(UUID owner, UUID project, long revision) {
        var policy = quota.lockPolicy(owner);
        projects.get(owner, project);
        projects.requireIdle(project);
        var plan = plans.requireRevision(project, revision);
        if (plan.scenes().isEmpty()) throw ApiError.invalid("영상을 생성하려면 장면을 한 개 이상 추가해 주세요.");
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
        requireQueueCapacity(1);
        var job = insert(project, request, plan, plan == null ? usage.count() : plan.scenes().size(), false);
        projects.touch(project);
        return get(owner, job);
    }

    @Transactional
    public List<Job> enqueueShorts(UUID owner, UUID project, List<EditPlan> edits) {
        var policy = quota.lockPolicy(owner);
        if (!policy.administratorExemption()) throw ApiError.forbidden();
        projects.get(owner, project, ProjectService.Kind.SHORTS);
        projects.requireIdle(project);
        return enqueueShortsLocked(owner, project, edits);
    }

    @Transactional
    public Job retryShort(UUID owner, UUID project, UUID id) {
        var policy = quota.lockPolicy(owner);
        if (!policy.administratorExemption()) throw ApiError.forbidden();
        projects.get(owner, project, ProjectService.Kind.SHORTS);
        projects.requireIdle(project);
        var previous = get(owner, id, ProjectService.Kind.SHORTS);
        if (!previous.projectId().equals(project)) throw jobMissing();
        if (!List.of("FAILED", "CANCELLED").contains(previous.status())) {
            throw new ApiError(409, "JOB_NOT_RETRYABLE", "실패하거나 취소된 작업만 다시 시작할 수 있습니다.");
        }
        return enqueueShortsLocked(owner, project, List.of(shortSnapshot(id))).getFirst();
    }

    EditPlan shortSnapshot(UUID id) {
        return EditPlan.decode(json, jdbc.queryForObject("select edit_snapshot::text from tb_video_job where id = ? and shorts",
                String.class, id));
    }

    private List<Job> enqueueShortsLocked(UUID owner, UUID project, List<EditPlan> edits) {
        var sources = plans.sources(project);
        for (var plan : edits) plan.validateSources(sources);
        guard.requireDisk(edits.stream().mapToLong(EditRenderer::reserve).sum());
        requireQueueCapacity(edits.size());
        var queued = new java.util.ArrayList<Job>();
        for (var plan : edits) {
            UUID job = insert(project, planRequest(plan), plan, plan.scenes().size(), true);
            queued.add(get(owner, job, ProjectService.Kind.SHORTS));
        }
        projects.touch(project);
        return queued;
    }

    private UUID insert(UUID project, Request request, EditPlan plan, long scenes, boolean shorts) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into tb_video_job(id, project_id, status, seconds, aspect, total_photos, edit_snapshot,
                                         duration_ms, shorts, created_at)
                values (?, ?, 'QUEUED', ?, ?, ?, cast(? as jsonb), ?, ?, clock_timestamp())
                """, id, project, request.seconds(), request.aspect().name(), scenes, plan == null ? null : plan.encode(json),
                plan == null ? null : plan.durationMs(), shorts);
        return id;
    }

    private void requireQueueCapacity(int count) {
        service.requireVideoIntake();
        jdbc.execute("select pg_advisory_xact_lock(73610430)");
        Long pending = jdbc.queryForObject("select count(*) from tb_video_job where status in ('QUEUED','RENDERING')", Long.class);
        if (pending + count > 20) throw new ApiError(429, "RENDER_QUEUE_FULL", "영상 생성 대기열이 가득 찼습니다.");
    }

    static ApiError jobMissing() {
        return new ApiError(404, "JOB_NOT_FOUND", "영상 생성 작업을 찾을 수 없습니다.");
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
                where p.owner_id = ? and p.kind = 'PROJECT' and j.created_at >= ? and j.status in ('QUEUED','RENDERING','COMPLETED')
                """, (r, n) -> new Usage(photoAndVideoBytes, r.getLong(1), r.getLong(2)), day, owner, month);
    }

    private static Instant time(Timestamp timestamp) { return timestamp == null ? null : timestamp.toInstant(); }
}
