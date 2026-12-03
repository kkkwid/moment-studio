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
@RequestMapping("/api/v1/projects/{project}/media")
class MediaController {
    private final MediaService media;

    MediaController(MediaService media) { this.media = media; }

    @GetMapping
    MediaService.Page list(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID project,
                           @RequestParam(defaultValue = "0") int page) {
        return media.list(ProjectController.owner(jwt), project, page);
    }

    @PostMapping(consumes = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    MediaService.Photo upload(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID project, @RequestParam String name,
                              HttpServletRequest request) throws IOException {
        return media.upload(ProjectController.owner(jwt), project, name, request.getContentLengthLong(), request.getInputStream());
    }

    @DeleteMapping("/{photo}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID project, @PathVariable UUID photo) {
        media.remove(ProjectController.owner(jwt), project, photo);
    }
}
