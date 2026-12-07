package studio.moment.video;

import java.io.InputStream;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import studio.moment.common.ApiError;
import studio.moment.admin.ServiceSettings;
import studio.moment.user.AccountRepository;

@Service
class MediaService {
    record Photo(UUID id, String label, long bytes, String format, Integer durationMs, boolean audio, Instant expiresAt) {}
    record Usage(long count, long bytes, long videoCount) {}
    record Page(List<Photo> items, boolean hasMore, Usage usage) {}
    private record Cleanup(UUID id, UUID owner, UUID project) {}

    private static final RowMapper<Photo> PHOTO = (row, index) -> new Photo(row.getObject("id", UUID.class),
            row.getString("label"), row.getLong("bytes"), row.getString("format"), row.getObject("duration_ms", Integer.class),
            row.getBoolean("audio"), row.getTimestamp("expires_at").toInstant());

    private final JdbcTemplate jdbc;
    private final ServiceSettings service;
    private final ProjectService projects;
    private final QuotaService quota;
    private final ResourceGuard guard;
    private final VideoStorage storage;
    private final TransactionTemplate transactions;
    private final AccountRepository accounts;
    private final MediaModeration moderation;
    private final MediaReviews reviews;

    MediaService(JdbcTemplate jdbc, ProjectService projects, QuotaService quota, ResourceGuard guard,
                 VideoStorage storage, TransactionTemplate transactions, AccountRepository accounts, ServiceSettings service,
                 MediaModeration moderation, MediaReviews reviews) {
        this.jdbc = jdbc;
        this.service = service;
        this.projects = projects;
        this.quota = quota;
        this.guard = guard;
        this.storage = storage;
        this.transactions = transactions;
        this.accounts = accounts;
        this.moderation = moderation;
        this.reviews = reviews;
    }

    Page list(UUID owner, UUID project, int page) {
        return list(owner, project, page, ProjectService.Kind.PROJECT);
    }

    Page list(UUID owner, UUID project, int page, ProjectService.Kind kind) {
        if (page < 0) throw ApiError.invalid("페이지 번호를 확인해 주세요.");
        projects.get(owner, project, kind);
        var rows = jdbc.query("""
                select id, label, bytes, format, duration_ms, audio, expires_at from tb_project_photo
                where project_id = ? and removed_at is null and expires_at > now() order by sequence
                limit 51 offset ?
                """, PHOTO, project, 50L * page);
        return new Page(rows.size() > 50 ? rows.subList(0, 50) : rows, rows.size() > 50, projectUsage(project));
    }

    Photo upload(UUID owner, UUID project, String originalName, long contentLength, InputStream input,
                 ProjectService.Kind kind, boolean moderationConsent) {
        projects.get(owner, project, kind);
        service.requireVideoIntake();
        String label = label(originalName);
        moderation.requireReady(moderationConsent);
        long maxBytes = kind == ProjectService.Kind.SHORTS ? ResourceGuard.MAX_SHORT_SOURCE_BYTES : ResourceGuard.MAX_FILE_BYTES;
        guard.beginUpload(contentLength, maxBytes);
        try {
            var staged = storage.stage(input, maxBytes);
            try {
                boolean reviewed = moderation.policy().enabled() && reviews.approved(owner, project, staged.digest());
                if (!reviewed) {
                    try {
                        moderation.check(label, staged);
                    } catch (MediaModeration.Blocked blocked) {
                        UUID review = reviews.record(owner, project, staged.digest(), blocked.category);
                        throw new ApiError(422, blocked.body().get("code"), blocked.getMessage() + " 재검토 번호 " + review);
                    }
                }
                return transactions.execute(status -> {
                    var admitted = admit(owner, project, label, staged, kind);
                    if (reviewed) reviews.consume(owner, project, staged.digest());
                    return admitted;
                });
            } finally {
                storage.discard(staged.path());
            }
        } finally {
            guard.endUpload(maxBytes);
        }
    }

    private Photo admit(UUID owner, UUID project, String label, VideoStorage.Staged staged, ProjectService.Kind kind) {
        var policy = quota.lockPolicy(owner);
        service.requireVideoIntake();
        projects.get(owner, project, kind);
        projects.requireIdle(project);
        var usage = projectUsage(project);
        if (kind == ProjectService.Kind.SHORTS) {
            if (!policy.administratorExemption()) throw ApiError.forbidden();
            if (usage.count() != 0) {
                throw new ApiError(409, "SHORTS_SOURCE_EXISTS", "이미 원본이 등록된 프로젝트입니다.");
            }
            if (staged.media().durationMs() == null || staged.media().durationMs() < ShortsStudio.MIN_CLIP_SECONDS * 1000) {
                throw new ApiError(422, "SHORTS_SOURCE_DURATION", "5초 이상인 동영상을 등록해 주세요.");
            }
        }
        var duplicate = jdbc.queryForObject("""
                select exists (select 1 from tb_project_photo where project_id = ? and sha256 = ?
                               and removed_at is null and expires_at > now())
                """, Boolean.class, project, staged.digest());
        if (Boolean.TRUE.equals(duplicate)) throw new ApiError(409, "DUPLICATE_PHOTO", "이미 등록된 파일입니다.");
        if (usage.count() >= ResourceGuard.MAX_PROJECT_FILES) {
            throw new ApiError(422, "SYSTEM_FILE_LIMIT", "이 프로젝트의 서버 사진 한도에 도달했습니다.");
        }
        if (!policy.administratorExemption()) {
            var limits = policy.limits();
            if (usage.count() >= limits.maxFiles()) throw limit("PROJECT_FILE_LIMIT", "프로젝트 미디어 개수 한도를 초과했습니다.");
            if (staged.bytes() > limits.maxUploadBytes() - usage.bytes()) {
                throw limit("PROJECT_UPLOAD_LIMIT", "프로젝트 업로드 용량 한도를 초과했습니다.");
            }
            if (staged.bytes() > limits.maxStorageBytes() - ownerBytes(owner)) {
                throw limit("ACCOUNT_STORAGE_LIMIT", "계정 저장 공간 한도를 초과했습니다.");
            }
        }
        UUID id = UUID.randomUUID();
        var expiry = storage.expiry();
        jdbc.update("""
                insert into tb_project_photo(id, project_id, label, bytes, sha256, format, duration_ms, audio, expires_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, project, label, staged.bytes(), staged.digest(), staged.media().format(), staged.media().durationMs(), staged.media().audio(), Timestamp.from(expiry));
        projects.touch(project);
        var path = storage.photo(id);
        storage.move(staged.path(), path);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) storage.discard(path);
            }
        });
        return new Photo(id, label, staged.bytes(), staged.media().format(), staged.media().durationMs(), staged.media().audio(), expiry);
    }

    @Transactional
    public void remove(UUID owner, UUID project, UUID photo) {
        quota.lockPolicy(owner);
        projects.get(owner, project);
        projects.requireIdle(project);
        if (jdbc.update("""
                update tb_project_photo set removed_at = now()
                where project_id = ? and id = ? and removed_at is null and expires_at > now()
                """, project, photo) == 0) throw new ApiError(404, "PHOTO_NOT_FOUND", "사진을 찾을 수 없습니다.");
        projects.touch(project);
    }

    long ownerBytes(UUID owner) {
        return jdbc.queryForObject("""
                select coalesce(sum(bytes), 0) from (
                    select m.bytes from tb_project_photo m join tb_video_project p on p.id = m.project_id
                    where p.owner_id = ? and p.kind = 'PROJECT' and p.deleted_at is null and m.removed_at is null and m.expires_at > now()
                    union all
                    select o.bytes from tb_video_output o join tb_video_job j on j.id = o.id
                    join tb_video_project p on p.id = j.project_id
                    where p.owner_id = ? and p.kind = 'PROJECT' and p.deleted_at is null and o.deleted_at is null and o.expires_at > now()
                ) usage
                """, Long.class, owner, owner);
    }

    Usage projectUsage(UUID project) {
        return jdbc.queryForObject("""
                select count(*), coalesce(sum(bytes), 0), count(duration_ms) from tb_project_photo
                where project_id = ? and removed_at is null and expires_at > now()
                """, (row, n) -> new Usage(row.getLong(1), row.getLong(2), row.getLong(3)), project);
    }

    @Scheduled(fixedDelay = 60_000)
    void purgeExpired() {
        var entries = jdbc.query("""
                select m.id, p.owner_id, p.id from tb_project_photo m join tb_video_project p on p.id = m.project_id
                where not m.file_deleted and (m.expires_at <= now() or m.removed_at is not null or p.deleted_at is not null)
                  and not exists(select 1 from tb_video_job j where j.project_id = p.id and j.status in ('QUEUED','RENDERING'))
                order by m.expires_at limit 200
                """, (row, index) -> new Cleanup(row.getObject(1, UUID.class), row.getObject(2, UUID.class), row.getObject(3, UUID.class)));
        for (var entry : entries) {
            transactions.executeWithoutResult(status -> {
                accounts.lockById(entry.owner());
                var queued = jdbc.queryForObject("""
                        select exists(select 1 from tb_video_job where project_id = ? and status in ('QUEUED','RENDERING'))
                        """, Boolean.class, entry.project());
                if (!Boolean.TRUE.equals(queued) && storage.discard(storage.photo(entry.id()))) {
                    jdbc.update("update tb_project_photo set file_deleted = true where id = ?", entry.id());
                }
            });
        }
    }

    private static String label(String input) {
        String clean = input.replaceAll("[\\p{Cntrl}/\\\\]", "_").strip();
        if (clean.isEmpty() || clean.length() > 200) throw ApiError.invalid("파일 이름은 1~200자로 입력해 주세요.");
        return clean;
    }

    static ApiError limit(String code, String message) {
        return new ApiError(422, code, message);
    }
}
