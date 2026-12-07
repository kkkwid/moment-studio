package studio.moment.video;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import javax.sql.DataSource;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.Duration;
import java.util.List;
import java.util.HashSet;
import java.util.UUID;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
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
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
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

    @PostMapping("/batch")
    @ResponseStatus(HttpStatus.ACCEPTED)
    List<PromptVideos.Video> createBatch(@AuthenticationPrincipal Jwt token, @Valid @RequestBody PromptVideos.Batch request) {
        return videos.createBatch(AdminAccess.Actor.from(token), request);
    }

    @GetMapping("/archive")
    ResponseEntity<StreamingResponseBody> archive(@AuthenticationPrincipal Jwt token, @RequestParam List<UUID> clips) throws IOException {
        var paths = videos.archiveFiles(ProjectController.owner(token), clips);
        StreamingResponseBody stream = output -> {
            try (var zip = new ZipOutputStream(output)) {
                zip.setLevel(Deflater.NO_COMPRESSION);
                for (int i = 0; i < paths.size(); i++) {
                    zip.putNextEntry(new ZipEntry("short-" + clips.get(i) + ".mp4"));
                    Files.copy(paths.get(i), zip);
                    zip.closeEntry();
                }
            }
        };
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("prompt-highlights.zip").build().toString())
                .header("X-Accel-Buffering", "no").cacheControl(CacheControl.noStore()).body(stream);
    }

    @PostMapping("/{id}/scenes/{scene}/regenerate")
    @ResponseStatus(HttpStatus.ACCEPTED)
    PromptVideos.Video regenerate(@AuthenticationPrincipal Jwt token, @PathVariable UUID id, @PathVariable int scene,
                                  @Valid @RequestBody PromptVideos.Regenerate request) {
        return videos.regenerate(AdminAccess.Actor.from(token), id, scene, request);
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
    enum Mode { FULL, LOW_COST }
    record Request(@NotBlank @Size(max = 2000) String prompt, @NotNull @Pattern(regexp = "9:16|16:9") String aspect,
                   @AssertTrue boolean consent, Integer seconds, Mode mode, @Size(max = 100) String caption) {}
    record Batch(@NotNull @Valid Request video, @Min(1) @Max(MAX_RESULTS) int count) {}
    record Regenerate(@NotBlank @Size(max = 2000) String prompt, @AssertTrue boolean consent, @Size(max = 100) String caption) {}
    record Video(UUID id, String status, String aspect, String errorCode, Instant createdAt, Instant expiresAt,
                 int seconds, int totalScenes, int completedScenes, Mode mode, Integer replacementScene, boolean canRegenerate) {}
    record Page(boolean enabled, List<Video> items, boolean hasMore) {}
    private record Work(UUID id, String status, String prompt, String aspect, String operation,
                        int seconds, int completedScenes, int providerScenes, Mode mode, String caption, Integer replacementScene, UUID token) {
        int invocationCount() { return replacementScene == null ? providerScenes : 1; }
        int clipIndex() { return replacementScene == null ? completedScenes : replacementScene - 1; }
    }
    private static final int PROVIDER_SECONDS = 8;
    private static final int MAX_SCENES = 8;
    private static final int MAX_RESULTS = 3;
    private static final long MAX_ARCHIVE_BYTES = 256L * 1024 * 1024;
    private static final int TRIM_UNITS = 75;
    private static final int LOW_COST_SECONDS = 30;
    private static final int STILL_COUNT = 3;
    private static final long MAX_DOWNLOAD = ResourceGuard.MAX_FILE_BYTES;
    private static final String COLUMNS = "id,status,aspect,error_code,created_at,expires_at,target_seconds,completed_scenes,provider_scenes,mode,replacement_scene,artifacts_pending";
    private static final RowMapper<Video> VIDEO = (r, n) -> {
        int seconds = r.getInt("target_seconds");
        var expiry = r.getTimestamp("expires_at");
        boolean canRegenerate = "COMPLETED".equals(r.getString("status")) && expiry != null
                && expiry.toInstant().isAfter(Instant.now()) && (seconds == PROVIDER_SECONDS || r.getBoolean("artifacts_pending"));
        return new Video(r.getObject("id", UUID.class), r.getString("status"), r.getString("aspect"),
                r.getString("error_code"), r.getTimestamp("created_at").toInstant(),
                expiry == null ? null : expiry.toInstant(), seconds, r.getInt("provider_scenes"), r.getInt("completed_scenes"), Mode.valueOf(r.getString("mode")),
                r.getObject("replacement_scene", Integer.class), canRegenerate);
    };

    private final JdbcTemplate jdbc;
    private final AdminAccess access;
    private final AiEditBudget budget;
    private final VeoVideoClient provider;
    private final VideoStorage storage;
    private final ResourceGuard guard;
    private final ServiceSettings service;
    private final DataSource dataSource;
    private final TransactionTemplate transactions;
    private final EditRenderer renderer;
    private final PhotoRenderer workspace;
    private final SourceInspector inspector;
    private final ResourceGuard.Settings mediaSettings;
    private final long reserveKrw;
    private final String encryptionKey;

    PromptVideos(JdbcTemplate jdbc, AdminAccess access, AiEditBudget budget, VeoVideoClient provider,
                 VideoStorage storage, ResourceGuard guard, ServiceSettings service, DataSource dataSource,
                 TransactionTemplate transactions, EditRenderer renderer, PhotoRenderer workspace, SourceInspector inspector,
                 ResourceGuard.Settings mediaSettings,
                 @Value("${moment.prompt-video.reserve-krw:0}") long reserveKrw,
                 @Value("${moment.prompt-video.encryption-key:}") String encryptionKey) {
        this.jdbc = jdbc;
        this.access = access;
        this.budget = budget;
        this.provider = provider;
        this.storage = storage;
        this.guard = guard;
        this.service = service;
        this.dataSource = dataSource;
        this.transactions = transactions;
        this.renderer = renderer;
        this.workspace = workspace;
        this.inspector = inspector;
        this.mediaSettings = mediaSettings;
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
        return enqueueBatch(actor, request, 1).getFirst();
    }

    @Transactional
    public List<Video> createBatch(AdminAccess.Actor actor, Batch request) {
        return enqueueBatch(actor, request.video(), request.count());
    }

    private List<Video> enqueueBatch(AdminAccess.Actor actor, Request request, int count) {
        requireCreation(actor);
        int seconds = request.seconds() == null ? PROVIDER_SECONDS : request.seconds();
        if (seconds != PROVIDER_SECONDS && seconds != 30 && seconds != 45 && seconds != 60) {
            throw ApiError.invalid("영상 길이는 8초, 30초, 45초 또는 60초를 선택해 주세요.");
        }
        Mode mode = request.mode() == null ? Mode.FULL : request.mode();
        String caption = caption(mode, seconds, request.caption());
        reserve(actor.id(), count * (mode == Mode.LOW_COST ? 1 : sceneCount(seconds)));
        var queued = new ArrayList<Video>(count);
        for (int i = 0; i < count; i++) {
            queued.add(enqueue(UUID.randomUUID(), actor.id(), request.prompt(), request.aspect(), seconds, mode, caption, null, null));
        }
        return queued;
    }

    @Transactional
    public Video regenerate(AdminAccess.Actor actor, UUID originalId, int scene, Regenerate request) {
        requireCreation(actor);
        var original = jdbc.query("select " + COLUMNS + " from tb_prompt_video where id=? and owner_id=?",
                VIDEO, originalId, actor.id()).stream().findFirst().orElseThrow(PromptVideos::missing);
        if (!original.canRegenerate()) {
            throw new ApiError(409, "PROMPT_SCENES_UNAVAILABLE", "이 영상은 재생성에 필요한 원본 장면이 없습니다.");
        }
        if (scene < 1 || scene > original.totalScenes()) throw ApiError.invalid("다시 만들 장면의 번호를 확인해 주세요.");
        String caption = caption(original.mode(), original.seconds(), request.caption());
        reserve(actor.id(), 1);

        UUID id = UUID.randomUUID();
        if (original.totalScenes() > 1) inheritClips(id, originalId, original.totalScenes(), scene);
        return enqueue(id, actor.id(), request.prompt(), original.aspect(), original.seconds(), original.mode(),
                caption, originalId, scene);
    }

    private void inheritClips(UUID id, UUID original, int count, int replacement) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) discardClips(id);
            }
        });
        try {
            Files.createDirectories(storage.promptClips(id));
            for (int index = 0; index < count; index++) {
                // A hard link preserves the immutable scene even if the original job's retention period ends.
                if (index + 1 != replacement) Files.createLink(clip(id, index), clip(original, index));
            }
        } catch (IOException failure) {
            throw new ApiError(409, "PROMPT_SCENES_UNAVAILABLE", "재사용할 원본 장면을 저장소에서 준비하지 못했습니다.");
        }
    }

    private void requireCreation(AdminAccess.Actor actor) {
        access.lock(actor);
        service.requireVideoIntake();
        if (!enabled()) {
            throw new ApiError(503, "PROMPT_VIDEO_DISABLED", "프롬프트 영상 생성 설정을 완료해 주세요.");
        }
        if (Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from tb_prompt_video where owner_id=? and status in ('QUEUED','SUBMITTING','GENERATING','ASSEMBLING'))
                """, Boolean.class, actor.id()))) {
            throw new ApiError(409, "PROMPT_VIDEO_BUSY", "현재 영상 생성이 끝난 뒤 다시 요청해 주세요.");
        }
    }

    private void reserve(UUID owner, int calls) {
        if (budget.reserve(owner, reserveKrw * calls) == null) {
            throw new ApiError(422, "PROMPT_VIDEO_BUDGET", "이번 달 AI 예산이 부족합니다.");
        }
    }

    private static String caption(Mode mode, int seconds, String caption) {
        if (mode != Mode.LOW_COST) return null;
        if (seconds != LOW_COST_SECONDS || caption == null || caption.isBlank()
                || caption.codePoints().anyMatch(ch -> Character.isISOControl(ch) && ch != '\n')) {
            throw ApiError.invalid("저비용 모드는 30초이며 화면에 표시할 자막을 입력해야 합니다.");
        }
        return caption.strip();
    }

    private Video enqueue(UUID id, UUID owner, String prompt, String aspect, int seconds, Mode mode,
                          String caption, UUID original, Integer replacement) {
        return jdbc.queryForObject("""
                insert into tb_prompt_video(id,owner_id,prompt_ciphertext,aspect,status,target_seconds,artifacts_pending,
                    mode,caption_ciphertext,revision_of,replacement_scene)
                values (?,?,public.moment_encrypt_text(?,?),?,'QUEUED',?,?,?,public.moment_encrypt_text(?,?),?,?) returning
                """ + COLUMNS, VIDEO, id, owner, prompt.strip(), encryptionKey, aspect, seconds, seconds > PROVIDER_SECONDS,
                mode.name(), caption, encryptionKey, original, replacement);
    }

    private boolean enabled() {
        return provider.configured() && reserveKrw > 0 && reserveKrw <= Long.MAX_VALUE / (MAX_SCENES * MAX_RESULTS)
                && encryptionKey.getBytes(java.nio.charset.StandardCharsets.UTF_8).length >= 32;
    }

    Path file(UUID owner, UUID id) {
        boolean available = Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from tb_prompt_video where id=? and owner_id=?
                  and status='COMPLETED' and expires_at>now())
                """, Boolean.class, id, owner));
        Path path = storage.output(id);
        if (!available || !Files.isRegularFile(path)) throw missing();
        return path;
    }

    List<Path> archiveFiles(UUID owner, List<UUID> clips) throws IOException {
        if (clips.isEmpty() || clips.size() > MAX_RESULTS || new HashSet<>(clips).size() != clips.size()) {
            throw ApiError.invalid("서로 다른 프롬프트 영상 1~3개를 선택해 주세요.");
        }
        long total = 0;
        var paths = new ArrayList<Path>(clips.size());
        for (UUID id : clips) {
            var path = file(owner, id);
            total += Files.size(path);
            if (total > MAX_ARCHIVE_BYTES) throw ApiError.invalid("선택한 영상의 합계가 256 MiB를 초과했습니다.");
            paths.add(path);
        }
        return paths;
    }

    private static ApiError missing() {
        return new ApiError(404, "PROMPT_VIDEO_MISSING", "영상을 찾을 수 없습니다.");
    }

    private static int sceneCount(int seconds) {
        return (seconds + PROVIDER_SECONDS - 1) / PROVIDER_SECONDS;
    }

    @Scheduled(fixedDelayString = "${moment.prompt-video.poll-ms:5000}")
    void process() {
        jdbc.update("""
                update tb_prompt_video set status='FAILED',prompt_ciphertext=null,caption_ciphertext=null,operation=null,
                    claim_token=null,error_code='PROVIDER_TIMEOUT'
                where (status='SUBMITTING' and next_at<=now())
                   or (status in ('QUEUED','GENERATING','ASSEMBLING')
                       and created_at<=now()-interval '60 minutes' and next_at<=now())
                """);
        if (!enabled()) return;
        UUID token = UUID.randomUUID();
        var work = jdbc.query("""
                with selected as (
                    select p.id from tb_prompt_video p join tb_user u on u.user_id=p.owner_id
                    where p.status in ('QUEUED','GENERATING','ASSEMBLING') and p.next_at<=now() and u.user_status='APPROVED'
                      and exists(select 1 from tb_user_role where user_id=u.user_id and role_code='ROLE_ADMIN')
                    order by p.next_at,p.id limit 1 for update of p skip locked
                )
                update tb_prompt_video p set status=case when status='QUEUED' then 'SUBMITTING' else status end,
                    claim_token=?,next_at=now()+case when status='ASSEMBLING' then interval '61 minutes' else interval '3 minutes' end
                from selected where p.id=selected.id
                returning p.id,p.status,case when p.status='SUBMITTING' then public.moment_decrypt_text(p.prompt_ciphertext,?) end,
                    p.aspect,p.operation,p.target_seconds,p.completed_scenes,p.provider_scenes,p.mode,
                    case when p.status='ASSEMBLING' then public.moment_decrypt_text(p.caption_ciphertext,?) end,p.replacement_scene
                """, (r, n) -> new Work(r.getObject(1, UUID.class), r.getString(2), r.getString(3),
                r.getString(4), r.getString(5), r.getInt(6), r.getInt(7), r.getInt(8), Mode.valueOf(r.getString(9)),
                r.getString(10), r.getObject(11, Integer.class), token), token, encryptionKey, encryptionKey).stream().findFirst();
        work.ifPresent(this::run);
    }

    private void run(Work work) {
        try {
            switch (work.status()) {
                case "SUBMITTING" -> submit(work);
                case "GENERATING" -> collect(work);
                case "ASSEMBLING" -> assemble(work);
                default -> throw new IllegalStateException("Unexpected prompt video state");
            }
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            advanceAfterFailure(work);
        } catch (IOException | ApiError failure) {
            advanceAfterFailure(work);
        }
    }

    private void advanceAfterFailure(Work work) {
        switch (work.status()) {
            case "SUBMITTING" -> fail(work, "PROVIDER_ERROR");
            case "GENERATING" -> defer(work);
            default -> fail(work, "ASSEMBLY_FAILED");
        }
    }

    private void submit(Work work) throws IOException, InterruptedException {
        int count = work.providerScenes();
        String brief = work.prompt();
        if (count > 1 && work.replacementScene() == null) {
            int position = work.completedScenes() + 1;
            String direction = position == 1 ? "Open with a clear, visually interesting establishing shot."
                    : position == count ? "End with a visually satisfying conclusion to the sequence."
                    : "Show the next distinct visual development in the sequence.";
            brief = """
                    Create shot %d of %d for a short video. %s
                    Keep the subject, setting, visual style, and lighting consistent with this brief.
                    Generate only this shot, with one continuous camera view and no title overlays.
                    Creative brief: %s
                    """.formatted(position, count, direction, brief);
        }
        String operation = provider.submit(brief, work.aspect());
        jdbc.update("""
                update tb_prompt_video set status='GENERATING',
                    prompt_ciphertext=case when replacement_scene is not null or completed_scenes+1=provider_scenes then null else prompt_ciphertext end,
                    operation=?,claim_token=null,next_at=now() where id=? and claim_token=?
                """, operation, work.id(), work.token());
    }

    private void collect(Work work) throws IOException, InterruptedException {
        Path scene = clip(work.id(), work.clipIndex());
        if (work.seconds() > PROVIDER_SECONDS && Files.isRegularFile(scene)) {
            advanceScene(work);
            return;
        }
        var result = provider.poll(work.operation());
        if (!result.done()) {
            defer(work);
            return;
        }
        if (result.download() == null) {
            fail(work, "PROVIDER_REJECTED");
            return;
        }
        guard.beginUpload(-1, MAX_DOWNLOAD);
        try (var download = provider.download(result.download())) {
            if (download.length() > MAX_DOWNLOAD) {
                fail(work, "INVALID_VIDEO_OUTPUT");
                return;
            }
            VideoStorage.Staged staged;
            try {
                staged = storage.stage(download.stream(), MAX_DOWNLOAD);
            } catch (ApiError inspection) {
                if (List.of(413, 415, 422).contains(inspection.status())) {
                    fail(work, "INVALID_VIDEO_OUTPUT");
                    return;
                }
                throw inspection;
            }
            try {
                var data = staged.media();
                if (!data.format().equals("mp4") || data.durationMs() == null || data.durationMs() > 10_000
                        || (work.seconds() > PROVIDER_SECONDS && data.durationMs() < TRIM_UNITS * 100)) {
                    fail(work, "INVALID_VIDEO_OUTPUT");
                    return;
                }
                if (work.seconds() == PROVIDER_SECONDS) {
                    finish(work, staged.path(), 1);
                } else {
                    Files.createDirectories(scene.getParent());
                    transactions.executeWithoutResult(status -> {
                        if (advanceScene(work)) storage.move(staged.path(), scene);
                    });
                }
            } finally {
                storage.discard(staged.path());
            }
        } finally {
            guard.endUpload(MAX_DOWNLOAD);
        }
    }

    private Path clip(UUID id, int index) {
        return storage.promptClips(id).resolve(index + ".mp4");
    }

    private boolean advanceScene(Work work) {
        return jdbc.update("""
                update tb_prompt_video set completed_scenes=completed_scenes+1,
                    status=case when replacement_scene is not null or completed_scenes+1=provider_scenes then 'ASSEMBLING' else 'QUEUED' end,
                    operation=null,claim_token=null,next_at=now() where id=? and claim_token=?
                """, work.id(), work.token()) == 1;
    }

    private void assemble(Work work) throws IOException, InterruptedException {
        try (var connection = dataSource.getConnection()) {
            if (!VideoWorker.lock(connection, "select pg_try_advisory_lock(" + VideoWorker.WORKER_LOCK + ")")) {
                defer(work);
                return;
            }
            try {
                assembleWithLock(work);
            } finally {
                try {
                    VideoWorker.lock(connection, "select pg_advisory_unlock(" + VideoWorker.WORKER_LOCK + ")");
                } catch (SQLException failure) {
                    connection.abort(Runnable::run);
                    throw failure;
                }
            }
        } catch (SQLException failure) {
            throw new IOException("Video assembly lock unavailable", failure);
        }
    }

    private void assembleWithLock(Work work) throws IOException, InterruptedException {
        var inputs = new HashMap<UUID, Path>();
        var sources = new ArrayList<EditPlan.Source>();
        var scenes = new ArrayList<EditPlan.Scene>();
        for (int i = 0; i < work.providerScenes(); i++) {
            Path path = clip(work.id(), i);
            var data = inspector.inspect(path);
            UUID sourceId = UUID.randomUUID();
            inputs.put(sourceId, path);
            sources.add(new EditPlan.Source(sourceId, "", data.format(), data.durationMs(), data.audio()));
            int length = work.mode() == Mode.LOW_COST ? Math.min(PROVIDER_SECONDS * 10, data.durationMs() / 100) : TRIM_UNITS;
            scenes.add(new EditPlan.Scene(sourceId, 0, length, "", EditPlan.Tone.ORIGINAL,
                    EditPlan.Motion.STILL, EditPlan.Transition.CUT));
            if (work.mode() == Mode.LOW_COST) {
                int stillUnits = work.seconds() * 10 - length;
                for (int shot = 0; shot < STILL_COUNT; shot++) {
                    Path still = extractStill(work, path, shot, length);
                    UUID stillId = UUID.randomUUID();
                    inputs.put(stillId, still);
                    sources.add(new EditPlan.Source(stillId, "", "png", null, false));
                    int units = (shot + 1) * stillUnits / STILL_COUNT - shot * stillUnits / STILL_COUNT;
                    scenes.add(new EditPlan.Scene(stillId, 0, units, work.caption(), EditPlan.Tone.ORIGINAL,
                            shot == 1 ? EditPlan.Motion.ZOOM_OUT : EditPlan.Motion.ZOOM_IN, EditPlan.Transition.CUT));
                }
            }
        }
        var aspect = "9:16".equals(work.aspect()) ? VideoJobs.Aspect.PORTRAIT : VideoJobs.Aspect.LANDSCAPE;
        var plan = new EditPlan(aspect, EditPlan.Quality.HD, EditPlan.Fit.FIT, EditPlan.Music.NONE, 0, 100, scenes);
        workspace.cleanup(work.id());
        try {
            Path rendered = renderer.render(work.id(), plan, sources, inputs::get, ignored -> {}, () -> requireClaim(work));
            finish(work, rendered, work.invocationCount());
        } finally {
            workspace.cleanup(work.id());
            if (work.mode() == Mode.LOW_COST) {
                for (int shot = 0; shot < STILL_COUNT; shot++) storage.discard(stillPath(work.id(), shot));
            }
        }
    }

    private Path extractStill(Work work, Path source, int shot, int durationUnits)
            throws IOException, InterruptedException {
        requireClaim(work);
        guard.requireDisk(0);
        Path target = stillPath(work.id(), shot);
        long millis = (2L * shot + 1) * durationUnits * 100 / (2 * STILL_COUNT);
        var command = new ArrayList<>(List.of(mediaSettings.ffmpeg(), "-nostdin", "-v", "error", "-y",
                "-protocol_whitelist", "file", "-threads", "1",
                "-max_pixels", Long.toString(ResourceGuard.MAX_PHOTO_PIXELS),
                "-ss", java.math.BigDecimal.valueOf(millis, 3).toPlainString()));
        command.addAll(SourceInspector.containerInput("mp4"));
        command.addAll(List.of("-i", source.toString(), "-map", "0:v:0", "-frames:v", "1",
                "-vf", "scale=1280:1280:force_original_aspect_ratio=decrease", "-threads", "1", "-update", "1", target.toString()));
        MediaProcess.run(command, target.getParent(), Duration.ofSeconds(10), () -> requireClaim(work));
        if (!Files.isRegularFile(target) || Files.size(target) == 0) throw new IOException("Generated frame unavailable");
        return target;
    }

    private Path stillPath(UUID id, int shot) {
        return storage.promptClips(id).resolve("still-" + shot + ".png");
    }

    private void requireClaim(Work work) {
        if (!Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists(select 1 from tb_prompt_video where id=? and claim_token=?)
                """, Boolean.class, work.id(), work.token()))) {
            throw new ApiError(409, "WORKER_RESTARTED", "영상 생성 작업이 중단되었습니다.");
        }
    }

    private void finish(Work work, Path result, int scenes) {
        transactions.executeWithoutResult(status -> {
            if (jdbc.update("""
                    update tb_prompt_video set status='COMPLETED',caption_ciphertext=null,operation=null,claim_token=null,expires_at=?,completed_scenes=?
                    where id=? and claim_token=?
                    """, Timestamp.from(storage.expiry()), scenes, work.id(), work.token()) != 1) return;
            Path output = storage.output(work.id());
            storage.move(result, output);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) storage.discard(output);
                }
            });
        });
    }

    private void defer(Work work) {
        jdbc.update("update tb_prompt_video set claim_token=null,next_at=now()+interval '5 seconds' where id=? and claim_token=?",
                work.id(), work.token());
    }

    private void fail(Work work, String reason) {
        jdbc.update("""
                update tb_prompt_video set status='FAILED',prompt_ciphertext=null,caption_ciphertext=null,operation=null,claim_token=null,error_code=?
                where id=? and claim_token=?
                """, reason, work.id(), work.token());
    }

    private boolean discardClips(UUID id) {
        boolean removed = true;
        for (int i = 0; i < MAX_SCENES; i++) removed &= storage.discard(clip(id, i));
        for (int i = 0; i < STILL_COUNT; i++) removed &= storage.discard(stillPath(id, i));
        return removed && storage.discard(storage.promptClips(id));
    }

    @Scheduled(fixedDelay = 60_000)
    void purge() {
        for (UUID id : jdbc.queryForList("""
                select id from tb_prompt_video where artifacts_pending and
                    (status in ('FAILED','EXPIRED') or (status='COMPLETED' and expires_at<=now()))
                limit 200
                """, UUID.class)) {
            if (discardClips(id)) {
                workspace.cleanup(id);
                jdbc.update("update tb_prompt_video set artifacts_pending=false where id=?", id);
            }
        }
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
