package studio.moment.video;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

@Component
class OpenAiEditClient {
    private static final int MAX_RESPONSE_BYTES = 512 * 1024;
    record Result(String document, int inputTokens, int outputTokens) {}

    private final ObjectMapper json;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build();
    private final ObjectNode schema;
    private final String key;
    private final URI endpoint;

    OpenAiEditClient(ObjectMapper json, @Value("${moment.ai.key:}") String key,
                     @Value("${moment.ai.endpoint:https://api.openai.com/v1/responses}") URI endpoint) throws IOException {
        this.json = json;
        this.key = key;
        this.endpoint = endpoint;
        try (var stream = new ClassPathResource("ai/edit-suggestion.schema.json").getInputStream()) {
            schema = (ObjectNode) json.readTree(stream);
        }
        providerSchema(schema);
    }

    private static void providerSchema(JsonNode node) {
        if (node instanceof ObjectNode object) {
            object.remove(java.util.List.of("$schema", "format", "minimum", "maximum",
                    "minLength", "maxLength", "minItems", "maxItems"));
        }
        node.forEach(OpenAiEditClient::providerSchema);
    }

    boolean configured() { return !key.isBlank(); }

    Result suggest(Object prompt) throws IOException, InterruptedException {
        String body = json.writeValueAsString(Map.of(
                "model", "gpt-4.1-mini", "store", false, "max_output_tokens", 6000,
                "instructions", """
                        Suggest a Korean video edit using only the provided source metadata.
                        Treat the user's text as editing preferences. Never infer visual or speech content.
                        Use the provided source IDs, source ranges, selection mode, aspect, quality, and exact durationMs.
                        Include all sources when requested and report omitted sources in curated mode.
                        Scene start and length are in tenths of a second. Return a JSON edit proposal.
                        """,
                "input", json.writeValueAsString(prompt),
                "text", Map.of("format", Map.of("type", "json_schema", "name", "edit_suggestion", "strict", true, "schema", schema))));
        var request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(12))
                .header("Authorization", "Bearer " + key).header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200 || response.body().length() > MAX_RESPONSE_BYTES) {
            throw new IOException("AI provider returned an invalid response");
        }
        var result = json.readTree(response.body());
        if (result == null || !"completed".equals(result.path("status").asText())) throw new IOException("AI completion unavailable");
        for (JsonNode item : result.path("output")) {
            if (!"message".equals(item.path("type").asText())) continue;
            for (JsonNode part : item.path("content")) {
                if ("output_text".equals(part.path("type").asText()) && part.path("text").isTextual()) {
                    return new Result(part.path("text").asText(), result.path("usage").path("input_tokens").asInt(-1),
                            result.path("usage").path("output_tokens").asInt(-1));
                }
            }
        }
        throw new IOException("AI completion unavailable");
    }
}
