package studio.moment.video;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import studio.moment.common.ApiError;
import studio.moment.config.SecuritySettings;

@RestController
@RequestMapping("/api/v1/admin/shorts/projects")
class ShortsController {
    private static final ProjectService.Kind KIND = ProjectService.Kind.SHORTS;

    record Create(@NotBlank @Size(max = 100) String title, @AssertTrue boolean rightsConfirmed, ProjectService.ShortsWorkflow workflow) {}
    private static final String ARCHIVE_TICKET = "moment_shorts_archive";
    record ArchiveSelection(@jakarta.validation.constraints.NotEmpty @Size(max = ShortsStudio.MAX_CLIPS)
                            List<@jakarta.validation.constraints.NotNull UUID> clips) {}

    private final ProjectService projects;
    private final MediaService media;
    private final ShortsStudio shorts;
    private final VideoJobs jobs;
    private final VideoFiles files;
    private final SecuritySettings settings;

    ShortsController(ProjectService projects, MediaService media, ShortsStudio shorts, VideoJobs jobs,
                     VideoFiles files, SecuritySettings settings) {
        this.projects = projects;
        this.media = media;
        this.shorts = shorts;
        this.jobs = jobs;
        this.files = files;
        this.settings = settings;
    }

    @GetMapping
    ProjectService.Page list(@AuthenticationPrincipal Jwt token, @RequestParam(defaultValue = "0") int page,
                             @RequestParam(required = false) ProjectService.ShortsWorkflow workflow) {
        return projects.list(ProjectController.owner(token), page, KIND, workflow);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ProjectService.Project create(@AuthenticationPrincipal Jwt token, @Valid @RequestBody Create request) {
        return projects.create(ProjectController.owner(token), request.title(), KIND, request.workflow());
    }

    @GetMapping("/{id}")
    ShortsStudio.Detail detail(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        return shorts.detail(ProjectController.owner(token), id);
    }

    @PostMapping("/{id}/suggest")
    List<ShortsStudio.Cut> suggest(@AuthenticationPrincipal Jwt token, @PathVariable UUID id,
                                   @Valid @RequestBody ShortsStudio.Suggest request) {
        return shorts.suggest(ProjectController.owner(token), id, request);
    }

    @PostMapping("/{id}/highlights")
    ShortsStudio.HighlightSuggestion highlights(@AuthenticationPrincipal Jwt token, @PathVariable UUID id,
                                               @Valid @RequestBody ShortsStudio.Suggest request) {
        return shorts.highlights(ProjectController.owner(token), id, request);
    }

    @PostMapping("/{id}/clips")
    @ResponseStatus(HttpStatus.ACCEPTED)
    List<VideoJobs.Job> render(@AuthenticationPrincipal Jwt token, @PathVariable UUID id,
                              @Valid @RequestBody ShortsStudio.Batch request) {
        return shorts.render(ProjectController.owner(token), id, request);
    }

    @GetMapping("/{id}/clips/{clip}/edit")
    ShortsStudio.ClipEdit edit(@AuthenticationPrincipal Jwt token, @PathVariable UUID id, @PathVariable UUID clip) {
        return shorts.edit(ProjectController.owner(token), id, clip);
    }

    @PostMapping("/{id}/clips/{clip}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    VideoJobs.Job retry(@AuthenticationPrincipal Jwt token, @PathVariable UUID id, @PathVariable UUID clip) {
        return jobs.retryShort(ProjectController.owner(token), id, clip);
    }

    @PostMapping("/{id}/archive-ticket")
    ResponseEntity<Void> archiveTicket(@AuthenticationPrincipal Jwt token, @PathVariable UUID id,
                                       @Valid @RequestBody ArchiveSelection input) throws IOException {
        UUID owner = ProjectController.owner(token);
        shorts.archiveFiles(owner, id, input.clips());
        UUID anchor = input.clips().getFirst();
        String secret = files.issue(owner, UUID.fromString(token.getClaimAsString("sid")), anchor);
        var cookie = ResponseCookie.from(ARCHIVE_TICKET, secret)
                .path("/api/v1/admin/shorts/projects/" + id + "/archive/" + anchor).httpOnly(true)
                .secure(settings.cookieSecure()).sameSite(settings.cookieSameSite())
                .maxAge(Duration.ofMinutes(VideoFiles.TICKET_MINUTES)).build();
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie.toString()).build();
    }

    @GetMapping("/{id}/archive/{anchor}")
    ResponseEntity<StreamingResponseBody> archive(@PathVariable UUID id, @PathVariable UUID anchor,
            @CookieValue(name = ARCHIVE_TICKET, required = false) String ticket, @RequestParam List<UUID> clips) throws IOException {
        if (clips.isEmpty() || !clips.getFirst().equals(anchor)) throw ApiError.unauthorized();
        var paths = shorts.archiveFiles(files.ticketOwner(ticket, anchor), id, clips);
        StreamingResponseBody stream = output -> {
            try (var zip = new ZipOutputStream(output)) {
                zip.setLevel(Deflater.NO_COMPRESSION);
                for (int i = 0; i < paths.size(); i++) {
                    zip.putNextEntry(new ZipEntry(String.format(Locale.ROOT, "short-%02d.mp4", i + 1)));
                    Files.copy(paths.get(i), zip);
                    zip.closeEntry();
                }
            }
        };
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/zip"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("shorts-" + id + ".zip").build().toString())
                .header("X-Accel-Buffering", "no").cacheControl(CacheControl.noStore()).body(stream);
    }

    @PostMapping(value = "/{id}/source", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    MediaService.Photo source(@AuthenticationPrincipal Jwt token, @PathVariable UUID id,
                              @RequestParam String name, @RequestParam(defaultValue = "false") boolean moderationConsent,
                              HttpServletRequest request) throws IOException {
        UUID owner = ProjectController.owner(token);
        if (projects.shortsWorkflow(owner, id) == ProjectService.ShortsWorkflow.LINK) {
            throw ApiError.invalid("영상 링크 프로젝트에서는 링크로 원본을 가져와 주세요.");
        }
        return media.upload(owner, id, name, request.getContentLengthLong(), request.getInputStream(), KIND, moderationConsent);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        projects.delete(ProjectController.owner(token), id, KIND);
    }
}
