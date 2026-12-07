package studio.moment.video;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import studio.moment.admin.AdminAccess;
import studio.moment.common.ApiError;

@RestController
@RequestMapping("/api/v1/admin/media-reviews")
class MediaReviewController {
    private final MediaReviews reviews;

    MediaReviewController(MediaReviews reviews) { this.reviews = reviews; }

    @GetMapping
    MediaReviews.Page list(@RequestParam(defaultValue = "0") int page) {
        return reviews.list(page);
    }

    @PostMapping("/{id}/decision")
    void decide(@AuthenticationPrincipal Jwt token, @PathVariable UUID id,
                @Valid @RequestBody MediaReviews.Decision decision) {
        reviews.decide(AdminAccess.Actor.from(token), id, decision);
    }
}

@Service
class MediaReviews {
    record Entry(UUID id, UUID projectId, UUID ownerId, String category, String status,
                 Instant createdAt, String reason) {}
    record Page(List<Entry> items, boolean hasMore) {}
    record Decision(boolean approve, @NotBlank @Size(max = 300) String reason) {}

    private final JdbcTemplate jdbc;
    private final AdminAccess access;

    MediaReviews(JdbcTemplate jdbc, AdminAccess access) {
        this.jdbc = jdbc;
        this.access = access;
    }

    UUID record(UUID owner, UUID project, String digest, String category) {
        return jdbc.queryForObject("""
                insert into tb_media_review(id,project_id,owner_id,sha256,category,status)
                values (?,?,?,?,?,'PENDING')
                on conflict (project_id,owner_id,sha256) do update set category=excluded.category
                returning id
                """, UUID.class, UUID.randomUUID(), project, owner, digest, category);
    }

    boolean approved(UUID owner, UUID project, String digest) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from tb_media_review
                    where owner_id=? and project_id=? and sha256=? and status='APPROVED'
                    and reviewed_at > now() - interval '7 days')
                """, Boolean.class, owner, project, digest));
    }

    void consume(UUID owner, UUID project, String digest) {
        if (jdbc.update("""
                update tb_media_review set status='USED'
                where owner_id=? and project_id=? and sha256=? and status='APPROVED'
                  and reviewed_at > now() - interval '7 days'
                """, owner, project, digest) != 1) {
            throw new ApiError(409, "MEDIA_REVIEW_UNAVAILABLE", "사용할 수 있는 재등록 승인이 없습니다.");
        }
    }

    Page list(int page) {
        if (page < 0) throw ApiError.invalid("페이지 번호를 확인해 주세요.");
        var items = jdbc.query("""
                select id,project_id,owner_id,category,status,created_at,reason from tb_media_review
                order by (status='PENDING') desc,created_at desc,id limit 26 offset ?
                """, (r, n) -> new Entry(r.getObject(1, UUID.class), r.getObject(2, UUID.class), r.getObject(3, UUID.class),
                r.getString(4), r.getString(5), r.getTimestamp(6).toInstant(), r.getString(7)), 25L * page);
        return new Page(items.subList(0, Math.min(items.size(), 25)), items.size() > 25);
    }

    @Transactional
    public void decide(AdminAccess.Actor actor, UUID id, Decision decision) {
        access.lock(actor);
        String status = decision.approve() ? "APPROVED" : "REJECTED";
        String reason = decision.reason().strip();
        var owners = jdbc.query("""
                update tb_media_review set status=?,reason=?,reviewer_id=?,reviewed_at=now()
                where id=? and status='PENDING' returning owner_id
                """, (r, n) -> r.getObject(1, UUID.class), status, reason, actor.id(), id);
        if (owners.isEmpty()) throw new ApiError(409, "MEDIA_REVIEW_UNAVAILABLE", "이미 처리됐거나 존재하지 않는 검사 건입니다.");
        jdbc.update("insert into tb_audit_log(actor_id,user_id,action,details,created_at) values (?,?,?,?,now())",
                actor.id(), owners.getFirst(), "MEDIA_REVIEW_" + status, id + " · " + reason);
    }
}
