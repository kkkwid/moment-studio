package studio.moment.video;

import java.io.IOException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.UUID;
import javax.sql.DataSource;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import studio.moment.common.ApiError;

@Component
class VideoWorker {
    private static final int WORKER_LOCK = 73610431;
    private record Work(UUID id, UUID project, UUID owner, int seconds, VideoJobs.Aspect aspect, int count, String snapshot, boolean shorts) {}

    private final DataSource source;
    private final JdbcTemplate jdbc;
    private final PhotoRenderer renderer;
    private final EditRenderer editor;
    private final ObjectMapper json;
    private final VideoStorage storage;
    private final QuotaService quota;
    private final MediaService media;
    private final TransactionTemplate transactions;

    VideoWorker(DataSource source, JdbcTemplate jdbc, PhotoRenderer renderer, VideoStorage storage, QuotaService quota,
                MediaService media, TransactionTemplate transactions, EditRenderer editor, ObjectMapper json) {
        this.source = source;
        this.jdbc = jdbc;
        this.renderer = renderer;
        this.editor = editor;
        this.json = json;
        this.storage = storage;
        this.quota = quota;
        this.media = media;
        this.transactions = transactions;
    }

    @Scheduled(fixedDelay = 1000, initialDelay = 2000)
    void drain() throws SQLException {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from tb_video_job where status in ('QUEUED','RENDERING'))
                """, Boolean.class))) return;
        try (var connection = source.getConnection()) {
            if (!lock(connection, "select pg_try_advisory_lock(" + WORKER_LOCK + ")")) return;
            try {
                var abandoned = jdbc.query("""
                        update tb_video_job set status = 'FAILED', error_code = 'WORKER_RESTARTED', finished_at = now()
                        where status = 'RENDERING' returning id
                        """, (row, n) -> row.getObject(1, UUID.class));
                for (UUID id : abandoned) {
                    renderer.cleanup(id);
                    storage.discard(storage.output(id));
                }
                var work = jdbc.query("""
                        update tb_video_job j set status = 'RENDERING', started_at = now()
                        from (select id, project_id from tb_video_job where status = 'QUEUED'
                              order by created_at, id limit 1 for update skip locked) next
                        join tb_video_project p on p.id = next.project_id
                        where j.id = next.id and p.deleted_at is null
                        returning j.id, j.project_id, p.owner_id, j.seconds, j.aspect, j.total_photos, j.edit_snapshot::text, j.shorts
                        """, (row, n) -> new Work(row.getObject(1, UUID.class), row.getObject(2, UUID.class),
                        row.getObject(3, UUID.class), row.getInt(4), VideoJobs.Aspect.valueOf(row.getString(5)),
                        row.getInt(6), row.getString(7), row.getBoolean(8)));
                if (!work.isEmpty()) render(work.getFirst());
            } finally {
                try {
                    lock(connection, "select pg_advisory_unlock(" + WORKER_LOCK + ")");
                } catch (SQLException error) {
                    connection.abort(Runnable::run);
                    throw error;
                }
            }
        }
    }

    private void render(Work work) {
        try {
            var sources = jdbc.query("""
                    select m.id, m.label, m.format, m.duration_ms, m.audio
                    from tb_project_photo m join tb_video_job j on j.project_id = m.project_id
                    where j.id = ? and m.removed_at is null and not m.file_deleted
                        and m.created_at <= j.created_at and m.expires_at > j.created_at
                    order by m.sequence
                    """, (row, n) -> new EditPlan.Source(row.getObject(1, UUID.class), row.getString(2), row.getString(3),
                    row.getObject(4, Integer.class), row.getBoolean(5)), work.id());
            java.util.function.IntConsumer progress = count -> {
                int active = jdbc.update("update tb_video_job set processed_photos = ? where id = ? and status = 'RENDERING'",
                        count, work.id());
                if (active == 0) throw interrupted();
            };
            Runnable monitor = () -> {
                boolean active = Boolean.TRUE.equals(jdbc.queryForObject(
                        "select exists(select 1 from tb_video_job where id = ? and status = 'RENDERING')",
                        Boolean.class, work.id()));
                if (!active) throw interrupted();
            };
            monitor.run();
            Path result;
            if (work.snapshot() == null) {
                if (sources.size() != work.count()) throw new ApiError(422, "PHOTO_UNAVAILABLE", "원본 사진을 찾을 수 없습니다.");
                var photos = sources.stream().map(source -> new PhotoRenderer.Source(source.id(), source.format())).toList();
                result = renderer.render(work.id(), work.seconds(), work.aspect(), photos, progress, monitor);
            } else {
                result = editor.render(work.id(), EditPlan.decode(json, work.snapshot()), sources, progress, monitor);
            }
            finish(work, result, Files.size(result));
        } catch (ApiError error) {
            fail(work.id(), error.body().get("code"));
        } catch (IOException | RuntimeException error) {
            LoggerFactory.getLogger(VideoWorker.class).warn("Render {} stopped ({})", work.id(), error.getClass().getSimpleName());
            fail(work.id(), "RENDER_FAILED");
        } catch (InterruptedException error) {
            fail(work.id(), "WORKER_RESTARTED");
            Thread.currentThread().interrupt();
        } finally {
            renderer.cleanup(work.id());
        }
    }

    private void finish(Work work, Path result, long bytes) {
        transactions.executeWithoutResult(status -> {
            var policy = quota.lockPolicy(work.owner());
            if (work.shorts() && !policy.administratorExemption()) throw ApiError.forbidden();
            if (!policy.administratorExemption() && bytes > policy.limits().maxStorageBytes() - media.ownerBytes(work.owner())) {
                throw MediaService.limit("ACCOUNT_STORAGE_LIMIT", "완성 영상을 저장할 공간이 부족합니다.");
            }
            int active = jdbc.update("""
                    update tb_video_job set status = 'COMPLETED', finished_at = now()
                    where id = ? and status = 'RENDERING'
                    """, work.id());
            if (active == 0) throw interrupted();
            jdbc.update("insert into tb_video_output(id, bytes, expires_at) values (?, ?, ?)",
                    work.id(), bytes, Timestamp.from(storage.expiry()));
            Path out = storage.output(work.id());
            storage.move(result, out);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) storage.discard(out);
                }
            });
        });
    }

    private static ApiError interrupted() {
        return new ApiError(409, "WORKER_RESTARTED", "생성 작업이 이미 중단되었습니다.");
    }

    private void fail(UUID id, String reason) {
        jdbc.update("""
                update tb_video_job set status = 'FAILED', error_code = ?, finished_at = now()
                where id = ? and status = 'RENDERING'
                """, reason, id);
    }

    private static boolean lock(Connection connection, String sql) throws SQLException {
        try (var statement = connection.createStatement(); var rows = statement.executeQuery(sql)) {
            return rows.next() && rows.getBoolean(1);
        }
    }
}
