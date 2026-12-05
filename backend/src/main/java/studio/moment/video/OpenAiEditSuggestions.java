package studio.moment.video;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import studio.moment.common.ApiError;

@Service
class OpenAiEditSuggestions {
    record Request(@NotNull TemplateEditSuggestions.Style style, @NotNull AiEditSuggestions.Selection selection,
                   @NotNull VideoJobs.Aspect aspect, @NotNull EditPlan.Quality quality,
                   @NotNull @Size(max = 500) String instruction, @AssertTrue boolean consent,
                   boolean includeFrames, boolean frameConsent) {
        @AssertTrue(message = "대표 프레임을 보내려면 별도 동의가 필요합니다.")
        public boolean isFrameConsentValid() { return !includeFrames || frameConsent; }
    }
    record Response(String origin, String reason, AiEditSuggestions.Suggestion suggestion, int analyzedFrames) {}

    private final TemplateEditSuggestions templates;
    private final EditPlans edits;
    private final AiEditSuggestions validation;
    private final OpenAiEditClient client;
    private final AiEditBudget budget;
    private final RepresentativeFrames frames;
    private final long reserveKrw;

    OpenAiEditSuggestions(TemplateEditSuggestions templates, EditPlans edits, AiEditSuggestions validation,
                          OpenAiEditClient client, AiEditBudget budget, RepresentativeFrames frames,
                          @Value("${moment.ai.request-reserve-krw:0}") long reserveKrw) {
        this.templates = templates;
        this.edits = edits;
        this.validation = validation;
        this.client = client;
        this.budget = budget;
        this.frames = frames;
        this.reserveKrw = reserveKrw;
    }

    Response suggest(UUID owner, UUID project, Request request) {
        var fallback = templates.suggest(owner, project, new TemplateEditSuggestions.Request(
                request.style(), request.selection(), request.aspect(), request.quality()));
        if (!client.configured() || reserveKrw <= 0) return fallback("AI 설정을 완료하면 AI 제안을 사용할 수 있습니다.", fallback);
        var sources = edits.read(owner, project).sources();
        if (sources.size() > 20) return fallback("AI 제안은 원본 20개까지 지원합니다.", fallback);
        var metadata = sources.stream().map(source -> Map.of("id", source.id(),
                "kind", source.durationMs() == null ? "photo" : "video",
                "durationUnits", source.durationMs() == null ? 0 : source.durationMs() / 100)).toList();
        try {
            var captured = request.includeFrames() ? frames.capture(sources) : List.<RepresentativeFrames.Frame>of();
            if (request.includeFrames() && captured.isEmpty()) {
                return fallback("대표 프레임을 준비할 수 없어 템플릿 제안을 만들었습니다.", fallback);
            }
            var reservation = budget.reserve(owner, reserveKrw);
            if (reservation == null) return fallback("이번 달 AI 예산이 부족합니다.", fallback);
            boolean allowShorter = request.includeFrames() && request.selection() == AiEditSuggestions.Selection.CURATED;
            var result = client.suggest(Map.of("instruction", request.instruction(), "style", request.style(),
                    "selection", request.selection(), "aspect", request.aspect(), "quality", request.quality(),
                    "durationMs", fallback.durationMs(), "allowShorter", allowShorter, "sources", metadata), captured);
            budget.recordTokens(reservation, result.inputTokens(), result.outputTokens());
            var suggestion = validation.validate(owner, project, result.document());
            boolean validDuration = allowShorter ? suggestion.durationMs() <= fallback.durationMs()
                    : suggestion.durationMs() == fallback.durationMs();
            if (!validDuration || suggestion.selection() != request.selection()
                    || suggestion.plan().aspect() != request.aspect() || suggestion.plan().quality() != request.quality()) {
                return fallback("AI 제안이 출력 설정과 일치하지 않았습니다.", fallback);
            }
            return new Response("OPENAI", null, suggestion, captured.size());
        } catch (ApiError | IOException failure) {
            return fallback("AI 제안을 사용할 수 없어 템플릿 제안을 준비했습니다.", fallback);
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            return fallback("AI 요청이 중단되어 템플릿 제안을 준비했습니다.", fallback);
        }
    }

    private static Response fallback(String reason, AiEditSuggestions.Suggestion suggestion) {
        return new Response("TEMPLATE", reason, suggestion, 0);
    }
}
