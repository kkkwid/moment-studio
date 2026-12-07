package studio.moment.video;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.*;
import studio.moment.common.ApiError;

@RestController
@RequestMapping("/api/v1/admin/shorts/projects/{id}")
class ShortsLinkController {
    private final ShortsLinks links;

    ShortsLinkController(ShortsLinks links) { this.links = links; }

    @PostMapping("/link")
    ShortsLinks.Result register(@AuthenticationPrincipal Jwt token, @PathVariable UUID id,
                                @Valid @RequestBody ShortsLinks.Request request) {
        return links.register(ProjectController.owner(token), id, request);
    }
}

@Service
class ShortsLinks {
    private static final String VIDEO_ID = "{videoId}";
    record Request(@NotBlank @Size(max = 4000) String url, @AssertTrue boolean rightsConfirmed, boolean moderationConsent) {}
    record Reference(String platform, String url) {}
    record Result(Reference reference, MediaService.Photo source) {}

    private final HttpClient http;
    private final Set<String> allowedHosts;
    private final String youtubeOriginalTemplate;
    private final JdbcTemplate jdbc;
    private final ProjectService projects;
    private final MediaService media;

    @Autowired
    ShortsLinks(JdbcTemplate jdbc, ProjectService projects, MediaService media,
                @Value("${moment.shorts.import-hosts:}") String allowlist,
                @Value("${moment.shorts.youtube-original-template:}") String youtubeOriginalTemplate) {
        this(jdbc, projects, media, allowlist, youtubeOriginalTemplate,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
    }

    ShortsLinks(JdbcTemplate jdbc, ProjectService projects, MediaService media, String allowlist,
                String youtubeOriginalTemplate, HttpClient http) {
        this.jdbc = jdbc;
        this.projects = projects;
        this.media = media;
        this.http = http;
        this.allowedHosts = Arrays.stream(allowlist.split(",")).map(String::strip).map(s -> s.toLowerCase(Locale.ROOT))
                .filter(s -> !s.isEmpty()).collect(Collectors.toUnmodifiableSet());
        this.youtubeOriginalTemplate = validateYoutubeTemplate(youtubeOriginalTemplate.strip(), allowedHosts);
    }

    Reference find(UUID project) {
        return jdbc.query("select platform,url from tb_shorts_reference where project_id=?",
                (r, n) -> new Reference(r.getString(1), r.getString(2)), project).stream().findFirst().orElse(null);
    }

    Result register(UUID owner, UUID id, Request request) {
        if (projects.shortsWorkflow(owner, id) == ProjectService.ShortsWorkflow.UPLOAD) {
            throw ApiError.invalid("영상 링크는 링크 하이라이트 프로젝트에서 등록해 주세요.");
        }
        var uri = parse(request.url().strip());
        var platform = platform(uri);
        if (platform != null) {
            if (!platform.platform().equals("YOUTUBE") || youtubeOriginalTemplate.isEmpty()) {
                saveReference(id, platform);
                return new Result(platform, null);
            }
            String videoId = URI.create(platform.url()).getRawQuery().substring("v=".length());
            var original = URI.create(youtubeOriginalTemplate.replace(VIDEO_ID, videoId));
            var source = importOriginal(owner, id, original, request.moderationConsent(), true);
            saveReference(id, platform);
            return new Result(platform, source);
        }
        return new Result(null, importOriginal(owner, id, uri, request.moderationConsent(), false));
    }

    private void saveReference(UUID project, Reference reference) {
        jdbc.update("""
                insert into tb_shorts_reference(project_id,platform,url) values (?,?,?)
                on conflict(project_id) do update set platform=excluded.platform,url=excluded.url
                """, project, reference.platform(), reference.url());
    }

    private MediaService.Photo importOriginal(UUID owner, UUID id, URI uri, boolean moderationConsent, boolean youtubeArchive) {
        if (!allowedHosts.contains(uri.getHost().toLowerCase(Locale.ROOT))) {
            throw ApiError.invalid("직접 영상 링크는 서버에 등록된 제공처의 주소만 사용할 수 있습니다.");
        }
        if (media.projectUsage(id).count() != 0) throw new ApiError(409, "SHORTS_SOURCE_EXISTS", "이미 원본이 등록된 프로젝트입니다.");
        try {
            for (InetAddress address : InetAddress.getAllByName(uri.getHost())) {
                byte[] bytes = address.getAddress();
                boolean ipv4Private = bytes.length == 4 && ((bytes[0] & 255) == 0
                        || ((bytes[0] & 255) == 100 && (bytes[1] & 192) == 64));
                boolean ipv6Private = bytes.length == 16 && (bytes[0] & 254) == 252;
                if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                        || address.isSiteLocalAddress() || address.isMulticastAddress() || ipv4Private || ipv6Private) {
                    throw ApiError.invalid("공개 영상 서버 주소를 입력해 주세요.");
                }
            }
            var response = http.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(12)).GET().build(),
                    HttpResponse.BodyHandlers.ofInputStream());
            try (var stream = response.body()) {
                if (youtubeArchive && (response.statusCode() == 404 || response.statusCode() == 410)) {
                    throw new ApiError(422, "SHORTS_YOUTUBE_ORIGINAL_MISSING", "원본 저장소에 이 YouTube 영상과 연결된 파일이 없습니다.");
                }
                if (response.statusCode() != 200) throw unavailable();
                CompletableFuture.delayedExecutor(120, TimeUnit.SECONDS).execute(() -> {
                    try { stream.close(); } catch (IOException ignored) { /* Already closed. */ }
                });
                return media.upload(owner, id, "링크 원본", response.headers().firstValueAsLong("Content-Length").orElse(-1),
                        stream, ShortsStudio.KIND, moderationConsent);
            }
        } catch (IOException failure) {
            throw unavailable();
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw unavailable();
        }
    }

    static String validateYoutubeTemplate(String template, Set<String> allowedHosts) {
        if (template.isEmpty()) return template;
        String marker = "MomentVideoId";
        try {
            URI uri = parse(template.replace(VIDEO_ID, marker));
            if (template.indexOf(VIDEO_ID) >= 0 && template.indexOf(VIDEO_ID) == template.lastIndexOf(VIDEO_ID)
                    && !template.contains(marker) && uri.getRawPath().contains(marker) && uri.getRawQuery() == null
                    && allowedHosts.contains(uri.getHost().toLowerCase(Locale.ROOT))) return template;
        } catch (ApiError ignored) {
            // Report a configuration error without logging the configured address.
        }
        throw new IllegalArgumentException("YouTube 원본 주소 템플릿에는 허용된 HTTPS 호스트와 경로의 {videoId}가 필요합니다.");
    }

    private static URI parse(String raw) {
        try {
            URI uri = URI.create(raw);
            if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null
                    && (uri.getPort() == -1 || uri.getPort() == 443) && uri.getFragment() == null) return uri;
        } catch (IllegalArgumentException ignored) {
            // The same error is returned for all malformed addresses.
        }
        throw ApiError.invalid("올바른 HTTPS 영상 주소를 입력해 주세요.");
    }

    private static Reference platform(URI uri) {
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        String path = uri.getRawPath();
        if (host.equals("youtu.be") || host.equals("youtube.com") || host.equals("www.youtube.com") || host.equals("m.youtube.com")) {
            String id = "";
            if (host.equals("youtu.be") || path.startsWith("/shorts/") || path.startsWith("/live/")) {
                id = path.substring(path.lastIndexOf('/') + 1);
            } else if (path.equals("/watch") && uri.getRawQuery() != null) {
                for (String parameter : uri.getRawQuery().split("&")) {
                    if (parameter.startsWith("v=")) { id = parameter.substring(2); break; }
                }
            }
            if (id.matches("[A-Za-z0-9_-]{11}")) return new Reference("YOUTUBE", "https://www.youtube.com/watch?v=" + id);
            throw ApiError.invalid("YouTube 영상 링크를 확인해 주세요.");
        }
        if (host.equals("tv.naver.com")) {
            if (path.matches("/v/[0-9]{1,20}")) return new Reference("NAVER", "https://tv.naver.com" + path);
            throw ApiError.invalid("네이버 TV 영상 링크를 확인해 주세요.");
        }
        return null;
    }

    private static ApiError unavailable() {
        return new ApiError(422, "SHORTS_LINK_UNAVAILABLE", "직접 링크에서 원본 영상을 가져올 수 없습니다.");
    }
}
