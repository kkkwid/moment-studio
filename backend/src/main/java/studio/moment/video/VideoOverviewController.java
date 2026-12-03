package studio.moment.video;

import java.io.IOException;
import java.nio.file.Files;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/video-overview")
class VideoOverviewController {
    record Jobs(long today, long month, long videos, long shorts, long queued, long rendering, long failed) {}
    record Storage(long sourceBytes, long outputBytes, long pendingCleanupBytes, Long totalBytes, Long usableBytes) {}
    record Overview(Jobs jobs, Storage storage) {}

    private final JdbcTemplate jdbc;
    private final ResourceGuard.Settings settings;

    VideoOverviewController(JdbcTemplate jdbc, ResourceGuard.Settings settings) {
        this.jdbc = jdbc;
        this.settings = settings;
    }

    @GetMapping
    Overview overview() {
        var now = Instant.now().atZone(ZoneId.of("Asia/Seoul"));
        var today = Timestamp.from(now.toLocalDate().atStartOfDay(now.getZone()).toInstant());
        var month = Timestamp.from(now.toLocalDate().withDayOfMonth(1).atStartOfDay(now.getZone()).toInstant());
        var jobs = jdbc.queryForObject("""
                select count(*) filter (where status = 'COMPLETED' and finished_at >= ?),
                       count(*) filter (where status = 'COMPLETED' and finished_at >= ?),
                       count(*) filter (where status = 'COMPLETED' and not shorts),
                       count(*) filter (where status = 'COMPLETED' and shorts),
                       count(*) filter (where status = 'QUEUED'),
                       count(*) filter (where status = 'RENDERING'),
                       count(*) filter (where status = 'FAILED')
                from tb_video_job
                """, (row, index) -> new Jobs(row.getLong(1), row.getLong(2), row.getLong(3), row.getLong(4),
                row.getLong(5), row.getLong(6), row.getLong(7)), today, month);

        Long total = null;
        Long usable = null;
        try {
            var disk = Files.getFileStore(settings.storage());
            total = disk.getTotalSpace();
            usable = disk.getUsableSpace();
        } catch (IOException unavailable) {
            // Stored media totals remain available when the filesystem cannot report capacity.
        }
        var volumeTotal = total;
        var volumeUsable = usable;
        var storage = jdbc.queryForObject("""
                with files as (
                    select m.bytes, false as output, (m.removed_at is not null or m.expires_at <= now() or p.deleted_at is not null) as due
                    from tb_project_photo m join tb_video_project p on p.id = m.project_id where not m.file_deleted
                    union all
                    select o.bytes, true, (o.deleted_at is not null or o.expires_at <= now() or p.deleted_at is not null)
                    from tb_video_output o join tb_video_job j on j.id = o.id
                    join tb_video_project p on p.id = j.project_id where not o.file_deleted
                )
                select coalesce(sum(bytes) filter (where not output), 0), coalesce(sum(bytes) filter (where output), 0),
                       coalesce(sum(bytes) filter (where due), 0) from files
                """, (row, index) -> new Storage(row.getLong(1), row.getLong(2), row.getLong(3), volumeTotal, volumeUsable));
        return new Overview(jobs, storage);
    }
}
