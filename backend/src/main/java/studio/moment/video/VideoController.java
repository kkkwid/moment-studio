package studio.moment.video;

import jakarta.validation.Valid;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import studio.moment.config.SecuritySettings;

@RestController
@RequestMapping("/api/v1")
class VideoController {
    record RenderRequest(@jakarta.validation.constraints.NotNull VideoJobs.Aspect aspect) {}

    private static final String TICKET = "moment_video";
    private final VideoJobs jobs;
    private final VideoFiles videos;
    private final EditPlans plans;
    private final AiEditSuggestions aiSuggestions;
    private final TemplateEditSuggestions templates;
    private final OpenAiEditSuggestions openAi;
    private final SecuritySettings settings;

    VideoController(VideoJobs jobs, VideoFiles videos, SecuritySettings settings, EditPlans plans,
                    AiEditSuggestions aiSuggestions, TemplateEditSuggestions templates, OpenAiEditSuggestions openAi) {
        this.jobs = jobs;
        this.videos = videos;
        this.settings = settings;
        this.plans = plans;
        this.aiSuggestions = aiSuggestions;
        this.templates = templates;
        this.openAi = openAi;
    }

    @GetMapping("/projects/{id}/jobs")
    List<VideoJobs.Job> list(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        return jobs.list(ProjectController.owner(token), id);
    }

    @GetMapping("/projects/{id}/render-estimate")
    VideoJobs.RenderEstimate estimate(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        return jobs.estimate(ProjectController.owner(token), id);
    }

    @PostMapping("/projects/{id}/render")
    @ResponseStatus(HttpStatus.ACCEPTED)
    VideoJobs.Job render(@AuthenticationPrincipal Jwt token, @PathVariable UUID id, @Valid @RequestBody RenderRequest input) {
        return jobs.enqueue(ProjectController.owner(token), id, input.aspect());
    }

    @GetMapping("/jobs/{id}")
    VideoJobs.Job job(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        return jobs.get(ProjectController.owner(token), id);
    }

    @PostMapping("/jobs/{id}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        jobs.cancel(ProjectController.owner(token), id);
    }

    @PostMapping("/jobs/{id}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    VideoJobs.Job retry(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        return jobs.retry(ProjectController.owner(token), id);
    }

    @GetMapping("/projects/{id}/edit-plan")
    EditPlans.Editor draft(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        return plans.read(ProjectController.owner(token), id);
    }

    @PutMapping("/projects/{id}/edit-plan")
    EditPlans.Editor save(@AuthenticationPrincipal Jwt token, @PathVariable UUID id, @Valid @RequestBody EditPlans.Save input) {
        return plans.save(ProjectController.owner(token), id, input);
    }

    @PostMapping(value = "/projects/{id}/edit-plan/validate-suggestion", consumes = MediaType.APPLICATION_JSON_VALUE)
    AiEditSuggestions.Suggestion validateSuggestion(@AuthenticationPrincipal Jwt token, @PathVariable UUID id,
                                                     @RequestBody String document) {
        return aiSuggestions.validate(ProjectController.owner(token), id, document);
    }

    @PostMapping("/projects/{id}/edit-plan/suggest-template")
    AiEditSuggestions.Suggestion suggestTemplate(@AuthenticationPrincipal Jwt token, @PathVariable UUID id,
            @Valid @RequestBody TemplateEditSuggestions.Request input) {
        return templates.suggest(ProjectController.owner(token), id, input);
    }

    @PostMapping("/projects/{id}/edit-plan/suggest-ai")
    OpenAiEditSuggestions.Response suggestAi(@AuthenticationPrincipal Jwt token, @PathVariable UUID id,
            @Valid @RequestBody OpenAiEditSuggestions.Request input) {
        return openAi.suggest(ProjectController.owner(token), id, input);
    }

    @PostMapping("/projects/{id}/render-edit")
    @ResponseStatus(HttpStatus.ACCEPTED)
    VideoJobs.Job renderEdit(@AuthenticationPrincipal Jwt token, @PathVariable UUID id,
                            @Valid @RequestBody EditPlans.Revision input) {
        return jobs.enqueueEdited(ProjectController.owner(token), id, input.revision());
    }

    @GetMapping("/users/me/usage")
    VideoJobs.Usage usage(@AuthenticationPrincipal Jwt token) {
        return jobs.usage(ProjectController.owner(token));
    }

    @PostMapping("/videos/{id}/ticket")
    ResponseEntity<Void> ticket(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        var renewable = videos.issue(ProjectController.owner(token), UUID.fromString(token.getClaimAsString("sid")), id);
        var cookie = ResponseCookie.from(TICKET, renewable).path("/api/v1/videos/" + id).httpOnly(true)
                .secure(settings.cookieSecure()).sameSite(settings.cookieSameSite())
                .maxAge(Duration.ofMinutes(VideoFiles.TICKET_MINUTES)).build();
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie.toString()).build();
    }

    @GetMapping({"/videos/{id}/preview", "/videos/{id}/download"})
    ResponseEntity<Resource> file(@AuthenticationPrincipal Jwt token,
                                  @CookieValue(name = TICKET, required = false) String access,
                                  @PathVariable UUID id, jakarta.servlet.http.HttpServletRequest request) {
        var file = token == null ? videos.forTicket(access, id) : videos.ownedFile(ProjectController.owner(token), id);
        var disposition = request.getRequestURI().endsWith("/download") ? ContentDisposition.attachment() : ContentDisposition.inline();
        return ResponseEntity.ok().contentType(MediaType.valueOf("video/mp4"))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.filename("moment-" + id + ".mp4").build().toString())
                .cacheControl(CacheControl.noStore()).body(new FileSystemResource(file));
    }

    @DeleteMapping("/videos/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        videos.remove(ProjectController.owner(token), id);
    }
}
