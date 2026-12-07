package studio.moment.video;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import studio.moment.common.ApiError;

@Service
class MediaModeration {
    record Policy(boolean enabled) {}
    static class Blocked extends ApiError {
        final String category;
        Blocked(String category) {
            super(422, "MEDIA_CONTENT_BLOCKED", "콘텐츠 검사에서 차단되어 원본을 등록할 수 없습니다.");
            this.category = category;
        }
    }
    private static final List<String> BLOCKED = List.of("sexual", "sexual/minors", "illicit",
            "illicit/violent", "violence/graphic");
    private static final int RESPONSE_LIMIT = 65_536;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private final RepresentativeFrames frames;
    private final ObjectMapper json;
    private final boolean enabled;
    private final String key;
    private final URI endpoint;

    MediaModeration(RepresentativeFrames frames, ObjectMapper json,
                    @Value("${moment.moderation.enabled:false}") boolean enabled,
                    @Value("${moment.moderation.key:}") String key,
                    @Value("${moment.moderation.endpoint:https://api.openai.com/v1/moderations}") URI endpoint) {
        this.frames = frames;
        this.json = json;
        this.enabled = enabled;
        this.key = key;
        this.endpoint = endpoint;
    }

    Policy policy() { return new Policy(enabled); }

    void requireReady(boolean consent) {
        if (!enabled) return;
        if (key.isBlank()) throw unavailable();
        if (!consent) throw new ApiError(422, "MEDIA_MODERATION_CONSENT_REQUIRED", "원본을 검사하려면 검사 자료 전송에 동의해 주세요.");
    }

    void check(String label, VideoStorage.Staged staged) {
        if (!enabled) return;
        try {
            var input = new ArrayList<Map<String, Object>>();
            input.add(Map.of("type", "text", "text", label));
            for (byte[] frame : frames.forModeration(staged)) {
                input.add(Map.of("type", "image_url", "image_url",
                        Map.of("url", "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(frame))));
            }
            String body = json.writeValueAsString(Map.of("model", "omni-moderation-latest", "input", input));
            var request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(12))
                    .header("Authorization", "Bearer " + key).header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            var response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() != 200 || response.body().length > RESPONSE_LIMIT) throw unavailable();
            var document = json.readTree(response.body());
            if (document == null) throw unavailable();
            var results = document.path("results");
            if (!results.isArray() || results.size() != 1) throw unavailable();
            var categories = results.get(0).path("categories");
            if (BLOCKED.stream().anyMatch(category -> !categories.path(category).isBoolean())) throw unavailable();
            for (String category : BLOCKED) {
                if (categories.path(category).booleanValue()) throw new Blocked(category);
            }
        } catch (IOException failure) {
            throw unavailable();
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw unavailable();
        }
    }

    private static ApiError unavailable() {
        return new ApiError(503, "MEDIA_MODERATION_UNAVAILABLE", "콘텐츠 검사를 완료할 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }
}
