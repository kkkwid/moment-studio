package studio.moment.video;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import studio.moment.admin.AdminAccess;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class ProjectController {
    record Title(@NotBlank @Size(max = 100) String title) {}

    private final ProjectService projects;
    private final QuotaService quota;

    ProjectController(ProjectService projects, QuotaService quota) {
        this.projects = projects;
        this.quota = quota;
    }

    @GetMapping("/projects")
    ProjectService.Page list(@AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "0") int page) {
        return projects.list(owner(jwt), page);
    }

    @PostMapping("/projects")
    @ResponseStatus(HttpStatus.CREATED)
    ProjectService.Project create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Title input) {
        return projects.create(owner(jwt), input.title());
    }

    @GetMapping("/projects/{id}")
    ProjectService.Project get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return projects.get(owner(jwt), id);
    }

    @PatchMapping("/projects/{id}")
    ProjectService.Project rename(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody Title input) {
        return projects.rename(owner(jwt), id, input.title());
    }

    @DeleteMapping("/projects/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        projects.delete(owner(jwt), id);
    }

    @GetMapping("/users/me/policy")
    QuotaService.Policy policy(@AuthenticationPrincipal Jwt jwt) {
        return quota.policy(owner(jwt));
    }

    @GetMapping("/admin/policies/video")
    QuotaService.Limits defaults() {
        return quota.defaults();
    }

    @PutMapping("/admin/policies/video")
    QuotaService.Limits defaults(@AuthenticationPrincipal Jwt token, @Valid @RequestBody QuotaService.Limits input) {
        return quota.setDefaults(AdminAccess.Actor.from(token), input);
    }

    @GetMapping("/admin/users/{id}/quota")
    QuotaService.Limits overrides(@PathVariable UUID id) {
        return quota.overrides(id);
    }

    @PutMapping("/admin/users/{id}/quota")
    QuotaService.Limits overrides(@PathVariable UUID id, @AuthenticationPrincipal Jwt token, @Valid @RequestBody QuotaService.Limits input) {
        return quota.setOverrides(AdminAccess.Actor.from(token), id, input);
    }

    static UUID owner(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
