package studio.moment.video;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import studio.moment.admin.AdminAccess;
import studio.moment.admin.ServiceSettings;
import studio.moment.common.ApiError;

@RestController
@RequestMapping("/api/v1/admin/shorts/prompt-videos")
class PromptVideoController {
    private final PromptVideos videos;

    PromptVideoController(PromptVideos videos) { this.videos = videos; }

    @GetMapping
    PromptVideos.Page list(@AuthenticationPrincipal Jwt token, @RequestParam(defaultValue = "0") int page) {
        return videos.list(ProjectController.owner(token), page);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    PromptVideos.Video create(@AuthenticationPrincipal Jwt token, @Valid @RequestBody PromptVideos.Request request) {
        return videos.create(AdminAccess.Actor.from(token), request);
    }

    @GetMapping("/{id}/download")
    ResponseEntity<FileSystemResource> download(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        Path path = videos.file(ProjectController.owner(token), id);
        return ResponseEntity.ok().contentType(MediaType.valueOf("video/mp4")).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("short-" + id + ".mp4").build().toString())
                .body(new FileSystemResource(path));
    }
}

@Service
class PromptVideos {
    record Request(@NotBlank @Size(max = 2000) String prompt, @NotNull @Pattern(regexp = "9:16|16:9") String aspect,
                   @AssertTrue boolean consent) {}
    record Video(UUID id, String status, String aspect, String errorCode, Instant createdAt, Instant expiresAt) {}
    record Page(boolean enabled, List<Video> items, boolean hasMore) {}
    private record Work(UUID id, String status, String prompt, String aspect, String operation) {}
    private static final long MAX_DOWNLOAD = ResourceGuard.MAX_FILE_BYTES;
    private static final String COLUMNS = "id,status,aspect,error_code,created_at,expires_at";
    private static final RowMapper<Video> VIDEO = (r, n) -> new Video(r.getObject("id", UUID.class), r.getString("status"),
            r.getString("aspect"), r.getString("error_code"), r.getTimestamp("created_at").toInstant(),
            r.getTimestamp("expires_at") == null ? null : r.getTimestamp("expires_at").toInstant());

    private final JdbcTemplate jdbc;
    private final AdminAccess access;
    private final AiEditBudget budget;
    private final VeoVideoClient provider;
    private final VideoStorage storage;
    private final ResourceGuard guard;
    private final ServiceSettings service;
    private final long reserveKrw;
    private final String encryptionKey;

    PromptVideos(JdbcTemplate jdbc, AdminAccess access, AiEditBudget budget, VeoVideoClient provider,
                 VideoStorage storage, ResourceGuard guard, ServiceSettings service,
                 @Value("${moment.prompt-video.reserve-krw:0}") long reserveKrw,
                 @Value("${moment.prompt-video.encryption-key:}") String encryptionKey) {
        this.jdbc = jdbc;
        this.access = access;
        this.budget = budget;
        this.provider = provider;
        this.storage = storage;
        this.guard = guard;
        this.service = service;
        this.reserveKrw = reserveKrw;
        this.encryptionKey = encryptionKey;
    }

    Page list(UUID owner, int page) {
        if (page < 0) throw ApiError.invalid("페이지 번호를 확인해 주세요.");
        var items = jdbc.query("select " + COLUMNS
                + " from tb_prompt_video where owner_id=? order by created_at desc,id limit 21 offset ?", VIDEO, owner, 20L * page);
        return new Page(enabled(), items.subList(0, Math.min(items.size(), 20)), items.size() > 20);
    }

    @Transactional
    public Video create(AdminAccess.Actor actor, Request request) {
        access.lock(actor);
        service.requireVideoIntake();
        if (!enabled()) {
            throw new ApiError(503, "PROMPT_VIDEO_DISABLED", "프롬프트 영상 생성 설정을 완료해 주세요.");
        }
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from tb_prompt_video where owner_id=? and status in ('QUEUED','SUBMITTING','GENERATING'))
                """, Boolean.class, actor.id()))) {
            throw new ApiError(409, "PROMPT_VIDEO_BUSY", "현재 영상 생성이 끝난 뒤 다시 요청해 주세요.");
        }
        if (budget.reserve(actor.id(), reserveKrw) == null) {
            throw new ApiError(422, "PROMPT_VIDEO_BUDGET", "이번 달 AI 예산이 부족합니다.");
        }
        return jdbc.queryForObject("""
                insert into tb_prompt_video(id,owner_id,prompt_ciphertext,aspect,status)
                values (?,?,public.moment_encrypt_text(?,?),?,'QUEUED') returning
                """ + COLUMNS, VIDEO, UUID.randomUUID(), actor.id(), request.prompt().strip(), encryptionKey, request.aspect());
    }

    private boolean enabled() {
        return provider.configured() && reserveKrw > 0 && encryptionKey.getBytes(java.nio.charset.StandardCharsets.UTF_8).length >= 32;
    }

    Path file(UUID owner, UUID id) {
        boolean available = Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from tb_prompt_video where id=? and owner_id=?
                  and status='COMPLETED' and expires_at>now())
                """, Boolean.class, id, owner));
        Path path = storage.output(id);
        if (!available || !Files.isRegularFile(path)) throw new ApiError(404, "PROMPT_VIDEO_MISSING", "영상을 찾을 수 없습니다.");
        return path;
    }

    @Scheduled(fixedDelayString = "${moment.prompt-video.poll-ms:5000}")
    void process() {
        jdbc.update("""
                update tb_prompt_video set status='FAILED',prompt_ciphertext=null,operation=null,error_code='PROVIDER_TIMEOUT'
                where (status='SUBMITTING' and next_at<=now())
                   or (status in ('QUEUED','GENERATING') and created_at<=now()-interval '30 minutes' and next_at<=now())
                """);
        if (!enabled()) return;
        var work = jdbc.query("""
                with selected as (
                    select p.id from tb_prompt_video p join tb_user u on u.user_id=p.owner_id
                    where p.status in ('QUEUED','GENERATING') and p.next_at<=now() and u.user_status='APPROVED'
                      and exists(select 1 from tb_user_role where user_id=u.user_id and role_code='ROLE_ADMIN')
                    order by p.next_at,p.id limit 1 for update of p skip locked
                )
                update tb_prompt_video p set status=case when status='QUEUED' then 'SUBMITTING' else status end,
                    next_at=now()+interval '3 minutes' from selected where p.id=selected.id
                returning p.id,p.status,public.moment_decrypt_text(p.prompt_ciphertext,?),p.aspect,p.operation
                """, (r, n) -> new Work(r.getObject(1, UUID.class), r.getString(2), r.getString(3), r.getString(4), r.getString(5)), encryptionKey)
                .stream().findFirst();
        work.ifPresent(this::run);
    }

    private void run(Work work) {
        try {
            if (work.status().equals("SUBMITTING")) {
                String operation = provider.submit(work.prompt(), work.aspect());
                jdbc.update("""
                        update tb_prompt_video set status='GENERATING', prompt_ciphertext=null,operation=?,next_at=now()
                        where id=? and status='SUBMITTING'
                        """, operation, work.id());
                return;
            }
            var result = provider.poll(work.operation());
            if (!result.done()) {
                retryPoll(work.id());
            } else if (result.download() == null) {
                fail(work.id(), "PROVIDER_REJECTED");
            } else {
                save(work.id(), result.download());
            }
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            if (work.status().equals("SUBMITTING")) fail(work.id(), "PROVIDER_ERROR");
            else retryPoll(work.id());
        } catch (IOException | ApiError failure) {
            if (work.status().equals("SUBMITTING")) fail(work.id(), "PROVIDER_ERROR");
            else retryPoll(work.id());
        }
    }

    private void retryPoll(UUID id) {
        jdbc.update("update tb_prompt_video set next_at=now()+interval '5 seconds' where id=? and status='GENERATING'", id);
    }

    private void fail(UUID id, String reason) {
        jdbc.update("""
                update tb_prompt_video set status='FAILED', prompt_ciphertext=null,operation=null,error_code=?
                where id=? and status in ('SUBMITTING','GENERATING')
                """, reason, id);
    }

    private void save(UUID id, String address) throws IOException, InterruptedException {
        guard.beginUpload(-1, MAX_DOWNLOAD);
        try (var download = provider.download(address)) {
            if (download.length() > MAX_DOWNLOAD) throw ResourceGuard.fileTooLarge(MAX_DOWNLOAD);
            var staged = storage.stage(download.stream(), MAX_DOWNLOAD);
            try {
                if (!staged.media().format().equals("mp4") || staged.media().durationMs() == null
                        || staged.media().durationMs() > 10_000) {
                    fail(id, "INVALID_VIDEO_OUTPUT");
                    return;
                }
                Path output = storage.output(id);
                storage.move(staged.path(), output);
                if (jdbc.update("""
                        update tb_prompt_video set status='COMPLETED', operation=null,expires_at=?
                        where id=? and status='GENERATING'
                        """, Timestamp.from(storage.expiry()), id) != 1) storage.discard(output);
            } finally {
                storage.discard(staged.path());
            }
        } finally {
            guard.endUpload(MAX_DOWNLOAD);
        }
    }

    @Scheduled(fixedDelay = 60_000)
    void purge() {
        for (UUID id : jdbc.queryForList("""
                select p.id from tb_prompt_video p join tb_user u on u.user_id=p.owner_id
                where p.status='COMPLETED' and (p.expires_at<=now() or u.user_status='WITHDRAWN') limit 200
                """, UUID.class)) {
            if (storage.discard(storage.output(id))) {
                jdbc.update("update tb_prompt_video set status='EXPIRED' where id=? and status='COMPLETED'", id);
            }
        }
    }
}
