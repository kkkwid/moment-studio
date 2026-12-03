package studio.moment.video;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/shorts/projects")
class ShortsController {
    private static final ProjectService.Kind KIND = ProjectService.Kind.SHORTS;

    record Create(@NotBlank @Size(max = 100) String title, @AssertTrue boolean rightsConfirmed) {}
    record Detail(ProjectService.Project project, MediaService.Photo source) {}

    private final ProjectService projects;
    private final MediaService media;

    ShortsController(ProjectService projects, MediaService media) {
        this.projects = projects;
        this.media = media;
    }

    @GetMapping
    ProjectService.Page list(@AuthenticationPrincipal Jwt token, @RequestParam(defaultValue = "0") int page) {
        return projects.list(ProjectController.owner(token), page, KIND);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    ProjectService.Project create(@AuthenticationPrincipal Jwt token, @Valid @RequestBody Create request) {
        return projects.create(ProjectController.owner(token), request.title(), KIND);
    }

    @GetMapping("/{id}")
    Detail detail(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        var owner = ProjectController.owner(token);
        var project = projects.get(owner, id, KIND);
        var sources = media.list(owner, id, 0, KIND).items();
        return new Detail(project, sources.isEmpty() ? null : sources.getFirst());
    }

    @PostMapping(value = "/{id}/source", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    MediaService.Photo source(@AuthenticationPrincipal Jwt token, @PathVariable UUID id,
                              @RequestParam String name, HttpServletRequest request) throws IOException {
        return media.upload(ProjectController.owner(token), id, name, request.getContentLengthLong(),
                request.getInputStream(), KIND);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        projects.delete(ProjectController.owner(token), id, KIND);
    }
}
