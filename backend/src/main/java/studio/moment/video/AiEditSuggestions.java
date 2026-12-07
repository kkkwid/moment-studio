package studio.moment.video;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import studio.moment.common.ApiError;

@Service
class AiEditSuggestions {
    private static final int MAX_DOCUMENT_BYTES = 896 * 1024;

    enum Selection { INCLUDE_ALL, CURATED }
    record Omission(@NotNull UUID sourceId, @NotBlank @Size(max = 200) String reason) {}
    record Group(@NotBlank @Size(max = 80) String title, @Min(1) int firstScene, @Min(1) int lastScene) {}
    record Suggestion(@NotBlank @Size(max = 100) String title, @NotBlank @Size(max = 80) String theme,
                      @Min(100) @Max(ResourceGuard.MAX_RENDER_SECONDS * 1000) int durationMs,
                      @NotBlank @Size(max = 200) String durationReason, @NotNull Selection selection,
                      @NotNull @Size(max = ResourceGuard.MAX_PROJECT_FILES) List<@NotNull @Valid Omission> omissions,
                      @NotNull @Size(max = ResourceGuard.MAX_PROJECT_FILES) List<@NotNull @Valid Group> groups,
                      @NotNull @Valid EditPlan plan) {}

    private final ProjectService projects;
    private final EditPlans edits;
    private final QuotaService quotas;
    private final Validator validator;
    private final ObjectReader reader;

    AiEditSuggestions(ProjectService projects, EditPlans edits, QuotaService quotas, Validator validator, ObjectMapper json) {
        this.projects = projects;
        this.edits = edits;
        this.quotas = quotas;
        this.validator = validator;
        reader = json.copy().disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
                .readerFor(Suggestion.class)
                .with(JsonParser.Feature.STRICT_DUPLICATE_DETECTION)
                .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                        DeserializationFeature.FAIL_ON_TRAILING_TOKENS,
                        DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES,
                        DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS,
                        DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
                .without(DeserializationFeature.ACCEPT_FLOAT_AS_INT);
    }

    @Transactional(readOnly = true)
    public Suggestion validate(UUID owner, UUID project, String document) {
        projects.get(owner, project);
        var suggestion = decode(document);
        return validate(suggestion, edits.sources(project), maximumSeconds(owner));
    }

    int maximumSeconds(UUID owner) {
        var policy = quotas.policy(owner);
        return policy.administratorExemption() ? ResourceGuard.MAX_RENDER_SECONDS
                : Math.min(ResourceGuard.MAX_RENDER_SECONDS, policy.limits().maxDurationSeconds());
    }

    static Suggestion validate(Suggestion suggestion, List<EditPlan.Source> sources, int maximumSeconds) {
        suggestion.plan().validateSources(sources);
        if (suggestion.durationMs() != suggestion.plan().durationMs()) {
            throw reject("추천 길이와 장면 길이의 합이 다릅니다.");
        }
        if (suggestion.durationMs() > maximumSeconds * 1000L) {
            throw new ApiError(422, "VIDEO_DURATION_LIMIT", "영상 길이 한도를 초과했습니다.");
        }
        validateSelection(suggestion, sources);
        validateGroups(suggestion);
        return suggestion;
    }

    private Suggestion decode(String document) {
        if (document.getBytes(StandardCharsets.UTF_8).length > MAX_DOCUMENT_BYTES) {
            throw new ApiError(413, "AI_SUGGESTION_TOO_LARGE", "편집 계획이 너무 큽니다.");
        }
        try {
            Suggestion suggestion = reader.readValue(document);
            if (suggestion == null || !validator.validate(suggestion).isEmpty() || suggestion.plan().scenes().isEmpty()) throw invalid();
            return suggestion;
        } catch (JsonProcessingException error) {
            throw invalid();
        }
    }

    private static void validateSelection(Suggestion suggestion, List<EditPlan.Source> sources) {
        var selected = suggestion.plan().scenes().stream().map(EditPlan.Scene::sourceId).collect(Collectors.toSet());
        var expected = new HashSet<UUID>();
        for (var source : sources) {
            if (!selected.contains(source.id())) expected.add(source.id());
        }
        if (suggestion.selection() == Selection.INCLUDE_ALL && !expected.isEmpty()) {
            throw reject("전체 사용 모드에서는 모든 원본을 장면에 포함해 주세요.");
        }
        var listed = new HashSet<UUID>();
        for (var omission : suggestion.omissions()) {
            if (!listed.add(omission.sourceId())) throw reject("제외한 원본을 중복해서 기록했습니다.");
        }
        if (!listed.equals(expected)) throw reject("제외 목록과 편집에 사용하지 않은 원본이 일치해야 합니다.");
    }

    private static void validateGroups(Suggestion suggestion) {
        if (suggestion.groups().isEmpty()) return;
        int next = 1;
        int scenes = suggestion.plan().scenes().size();
        for (var group : suggestion.groups()) {
            if (group.firstScene() != next || group.lastScene() < next || group.lastScene() > scenes) {
                throw reject("장면 그룹은 1번부터 빈 구간이나 중복 없이 이어져야 합니다.");
            }
            next = group.lastScene() + 1;
        }
        if (next != scenes + 1) throw reject("장면 그룹에 모든 장면을 포함해 주세요.");
    }

    private static ApiError invalid() {
        return new ApiError(400, "INVALID_AI_SUGGESTION", "AI 편집 계획의 JSON 형식을 확인해 주세요.");
    }

    private static ApiError reject(String message) {
        return new ApiError(422, "AI_SUGGESTION_REJECTED", message);
    }
}
