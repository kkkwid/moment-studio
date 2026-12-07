package studio.moment.video;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
class MediaController {
    private final MediaService media;
    private final MediaModeration moderation;

    MediaController(MediaService media, MediaModeration moderation) {
        this.media = media;
        this.moderation = moderation;
    }

    @GetMapping("/users/me/media-moderation")
    MediaModeration.Policy moderation() {
        return moderation.policy();
    }

    @GetMapping("/projects/{project}/media")
    MediaService.Page list(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID project,
                           @RequestParam(defaultValue = "0") int page) {
        return media.list(ProjectController.owner(jwt), project, page);
    }

    @PostMapping(value = "/projects/{project}/media", consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    MediaService.Photo upload(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID project, @RequestParam String name,
                              @RequestParam(defaultValue = "false") boolean moderationConsent, HttpServletRequest request)
            throws IOException {
        return media.upload(ProjectController.owner(jwt), project, name, request.getContentLengthLong(),
                request.getInputStream(), ProjectService.Kind.PROJECT, moderationConsent);
    }

    @DeleteMapping("/projects/{project}/media/{photo}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID project, @PathVariable UUID photo) {
        media.remove(ProjectController.owner(jwt), project, photo);
    }
}
