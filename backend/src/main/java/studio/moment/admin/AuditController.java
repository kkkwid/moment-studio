package studio.moment.admin;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import studio.moment.common.ApiError;

@RestController
@RequestMapping("/api/v1/admin/audit")
class AuditController {
    record Event(long id, String source, UUID actorId, UUID userId, String action, String details, Instant createdAt) {}
    record Page(List<Event> items, boolean hasMore) {}
    private static final int PAGE_SIZE = 25;
    private final JdbcTemplate jdbc;

    AuditController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    Page list(@RequestParam(defaultValue = "0") int page, @RequestParam(required = false) UUID user) {
        if (page < 0 || (long) page * PAGE_SIZE > Integer.MAX_VALUE) throw ApiError.invalid("페이지 번호를 확인해 주세요.");
        var items = jdbc.query("""
                select * from (
                    select log_id, 'audit' as source, actor_id, user_id, action, details, created_at
                    from tb_audit_log where (?::uuid is null or user_id = ?)
                    union all
                    select log_id, 'approval', admin_id, user_id, 'ACCOUNT_STATUS_CHANGED',
                           concat(previous_status, ' → ', new_status, coalesce(' · ' || reason, '')), created_at
                    from tb_user_approval_log where (?::uuid is null or user_id = ?)
                ) events
                order by created_at desc, source, log_id desc limit ? offset ?
                """, (row, index) -> new Event(row.getLong(1), row.getString(2), row.getObject(3, UUID.class),
                row.getObject(4, UUID.class), row.getString(5), row.getString(6), row.getTimestamp(7).toInstant()),
                user, user, user, user, PAGE_SIZE + 1, page * PAGE_SIZE);
        return new Page(items.subList(0, Math.min(items.size(), PAGE_SIZE)), items.size() > PAGE_SIZE);
    }
}
