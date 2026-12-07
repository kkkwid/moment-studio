package studio.moment.video;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
class VeoVideoClient {
    private static final String FILE = "/v1beta/files/[A-Za-z0-9_-]+:download";
    private static final String MODEL = "[A-Za-z0-9][A-Za-z0-9_.-]*";
    private static final String OPERATION = "models/" + MODEL + "/operations/[A-Za-z0-9_-]+";
    record Poll(boolean done, String download) {}
    record Download(long length, InputStream stream) implements AutoCloseable {
        @Override public void close() throws IOException { stream.close(); }
    }

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper json;
    private final String key;
    private final URI origin;
    private final String model;

    VeoVideoClient(ObjectMapper json, @Value("${moment.prompt-video.key:}") String key,
                   @Value("${moment.prompt-video.origin:https://generativelanguage.googleapis.com}") URI origin,
                   @Value("${moment.prompt-video.model:veo-3.1-fast-generate-preview}") String model) {
        this.json = json;
        this.key = key;
        this.origin = origin;
        if (!model.matches(MODEL)) throw new IllegalArgumentException("Invalid video model");
        this.model = model;
    }

    boolean configured() { return !key.isBlank(); }

    String submit(String prompt, String aspect) throws IOException, InterruptedException {
        String data = json.writeValueAsString(Map.of(
                "instances", List.of(Map.of("prompt", prompt)),
                "parameters", Map.of("aspectRatio", aspect, "durationSeconds", 8, "sampleCount", 1)));
        var request = api(origin.resolve("/v1beta/models/" + model + ":predictLongRunning"))
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString(data)).build();
        String operation = document(request).path("name").asText();
        if (!operation.matches(OPERATION)) throw new IOException("Invalid video operation");
        return operation;
    }

    Poll poll(String operation) throws IOException, InterruptedException {
        if (!operation.matches(OPERATION)) throw new IOException("Invalid video operation");
        var result = document(api(origin.resolve("/v1beta/" + operation)).GET().build());
        if (!result.path("done").asBoolean()) return new Poll(false, null);
        String file = result.path("response").path("generateVideoResponse").path("generatedSamples")
                .path(0).path("video").path("uri").asText();
        return new Poll(true, file.isBlank() ? null : file);
    }

    Download download(String address) throws IOException, InterruptedException {
        URI uri;
        try {
            uri = URI.create(address);
        } catch (IllegalArgumentException invalid) {
            throw new IOException("Invalid video URI", invalid);
        }
        if (!origin.getScheme().equals(uri.getScheme()) || !origin.getRawAuthority().equals(uri.getRawAuthority())
                || uri.getRawPath() == null || !uri.getRawPath().matches(FILE) || uri.getFragment() != null) {
            throw new IOException("Invalid video URI");
        }
        if (uri.getRawQuery() == null) uri = URI.create(uri.toString() + "?alt=media");
        var response = http.send(api(uri).GET().build(), HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() == 302 || response.statusCode() == 303 || response.statusCode() == 307) {
            response.body().close();
            URI signed;
            try {
                signed = URI.create(response.headers().firstValue("Location").orElse(""));
            } catch (IllegalArgumentException invalid) {
                throw new IOException("Invalid video download redirect", invalid);
            }
            if (!"https".equals(signed.getScheme()) || !"storage.googleapis.com".equals(signed.getRawAuthority())) {
                throw new IOException("Invalid video download redirect");
            }
            response = http.send(HttpRequest.newBuilder(signed).timeout(Duration.ofSeconds(12)).GET().build(),
                    HttpResponse.BodyHandlers.ofInputStream());
        }
        if (response.statusCode() != 200) {
            response.body().close();
            throw new IOException("Video download unavailable");
        }
        InputStream stream = response.body();
        CompletableFuture.delayedExecutor(60, TimeUnit.SECONDS).execute(() -> {
            try { stream.close(); } catch (IOException ignored) { /* The download was already closed. */ }
        });
        return new Download(response.headers().firstValueAsLong("Content-Length").orElse(-1), stream);
    }

    private HttpRequest.Builder api(URI uri) {
        return HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(12)).header("x-goog-api-key", key);
    }

    private JsonNode document(HttpRequest request) throws IOException, InterruptedException {
        var response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() != 200 || response.body().length > 65_536) throw new IOException("Video provider unavailable");
        var result = json.readTree(response.body());
        if (result == null || !result.isObject()) throw new IOException("Invalid video provider response");
        return result;
    }
}
