package studio.moment.video;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import studio.moment.common.ApiError;

class ShortsLinksTest {
    private static final String HOST = "192.0.2.1";
    private static final String TEMPLATE = "https://" + HOST + "/originals/{videoId}.mp4";
    private static final String VIDEO_ID = "abcd1234XYZ";
    private final UUID owner = UUID.randomUUID();
    private final UUID project = UUID.randomUUID();
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ProjectService projects = mock(ProjectService.class);
    private final MediaService media = mock(MediaService.class);
    private final HttpClient http = mock(HttpClient.class);
    private final ShortsLinks links = new ShortsLinks(jdbc, projects, media, HOST, TEMPLATE, http);

    @Test
    void importsAuthorizedOriginalFromYoutubeWatchLink() throws Exception {
        var stream = new ByteArrayInputStream(new byte[10]);
        stubArchive(200, stream);
        var photo = new MediaService.Photo(UUID.randomUUID(), "링크 원본", 10, "mp4", 45_000, false, Instant.EPOCH);
        when(media.upload(owner, project, "링크 원본", 10L, stream, ShortsStudio.KIND, true)).thenReturn(photo);

        var result = links.register(owner, project, new ShortsLinks.Request(
                "https://www.youtube.com/watch?v=" + VIDEO_ID + "&t=8", true, true));

        var request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).send(request.capture(), any());
        assertThat(request.getValue().uri()).isEqualTo(URI.create("https://" + HOST + "/originals/" + VIDEO_ID + ".mp4"));
        assertThat(result.source()).isEqualTo(photo);
        assertThat(result.reference()).isEqualTo(new ShortsLinks.Reference("YOUTUBE", "https://www.youtube.com/watch?v=" + VIDEO_ID));
        verify(jdbc).update(any(String.class), eq(project), eq("YOUTUBE"), eq(result.reference().url()));
    }

    @Test
    void missingOriginalLeavesReferenceAndMediaUnchanged() throws Exception {
        stubArchive(404, new ByteArrayInputStream(new byte[0]));

        assertThatThrownBy(() -> links.register(owner, project,
                new ShortsLinks.Request("https://youtu.be/" + VIDEO_ID, true, true)))
                .isInstanceOf(ApiError.class).hasMessageContaining("연결된 파일이 없습니다");

        verify(media).projectUsage(project);
        verifyNoInteractions(jdbc);
    }

    @Test
    void rejectsArchiveTemplateWithoutAPathPlaceholderOnAnAllowedHttpsHost() {
        for (String invalid : List.of("http://" + HOST + "/{videoId}", "https://other.invalid/{videoId}",
                "https://" + HOST + "/original.mp4?id={videoId}", "https://" + HOST + "/original.mp4",
                "https://" + HOST + "/{videoId}/{videoId}")) {
            assertThatThrownBy(() -> ShortsLinks.validateYoutubeTemplate(invalid, Set.of(HOST)))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @SuppressWarnings("unchecked")
    private void stubArchive(int status, InputStream stream) throws Exception {
        when(projects.shortsWorkflow(owner, project)).thenReturn(ProjectService.ShortsWorkflow.LINK);
        when(media.projectUsage(project)).thenReturn(new MediaService.Usage(0, 0, 0));
        HttpResponse<InputStream> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(stream);
        when(response.headers()).thenReturn(HttpHeaders.of(Map.of("Content-Length", List.of("10")), (name, value) -> true));
        when(http.<InputStream>send(any(), any())).thenReturn(response);
    }
}
