package studio.moment.video;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import studio.moment.admin.AdminAccess;

@RestController
@RequestMapping("/api/v1/admin/video-jobs")
class VideoOperationsController {
    private final VideoOperations operations;

    VideoOperationsController(VideoOperations operations) {
        this.operations = operations;
    }

    @GetMapping
    VideoOperations.Page list(@RequestParam(required = false) VideoOperations.Status status,
                              @RequestParam(required = false) ProjectService.Kind kind,
                              @RequestParam(required = false) UUID owner,
                              @RequestParam(defaultValue = "0") int page) {
        return operations.list(status, kind, owner, page);
    }

    @PostMapping("/{id}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        operations.cancel(AdminAccess.Actor.from(token), id);
    }

    @PostMapping("/{id}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    VideoJobs.Job retry(@AuthenticationPrincipal Jwt token, @PathVariable UUID id) {
        return operations.retry(AdminAccess.Actor.from(token), id);
    }
}
