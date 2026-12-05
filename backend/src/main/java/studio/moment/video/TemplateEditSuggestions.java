package studio.moment.video;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import studio.moment.common.ApiError;

@Service
class TemplateEditSuggestions {
    enum Style {
        TRAVEL("차분한 여행", EditPlan.Fit.BLUR, EditPlan.Music.AMBIENT, EditPlan.Tone.WARM, EditPlan.Transition.FADE),
        HIGHLIGHTS("빠른 하이라이트", EditPlan.Fit.CROP, EditPlan.Music.PULSE, EditPlan.Tone.COOL, EditPlan.Transition.CUT),
        MONO("흑백 기록", EditPlan.Fit.FIT, EditPlan.Music.NONE, EditPlan.Tone.MONO, EditPlan.Transition.CUT);

        final String title;
        final EditPlan.Fit fit;
        final EditPlan.Music music;
        final EditPlan.Tone tone;
        final EditPlan.Transition transition;

        Style(String title, EditPlan.Fit fit, EditPlan.Music music, EditPlan.Tone tone, EditPlan.Transition transition) {
            this.title = title;
            this.fit = fit;
            this.music = music;
            this.tone = tone;
            this.transition = transition;
        }
    }

    record Request(@NotNull Style style, @NotNull AiEditSuggestions.Selection selection,
                   @Min(1) @Max(ResourceGuard.MAX_RENDER_SECONDS) Integer seconds,
                   @NotNull VideoJobs.Aspect aspect, @NotNull EditPlan.Quality quality) {}

    private final ProjectService projects;
    private final EditPlans edits;
    private final AiEditSuggestions validation;

    TemplateEditSuggestions(ProjectService projects, EditPlans edits, AiEditSuggestions validation) {
        this.projects = projects;
        this.edits = edits;
        this.validation = validation;
    }

    @Transactional(readOnly = true)
    public AiEditSuggestions.Suggestion suggest(UUID owner, UUID project, Request input) {
        projects.get(owner, project);
        var sources = edits.sources(project);
        if (sources.isEmpty()) throw ApiError.invalid("사진이나 동영상을 한 개 이상 등록해 주세요.");
        int maximum = validation.maximumSeconds(owner);
        if (input.seconds() != null && input.seconds() > maximum) {
            throw new ApiError(422, "VIDEO_DURATION_LIMIT", "영상 길이 한도를 초과했습니다.");
        }

        int defaultUnits = sources.stream().mapToInt(source -> Math.min(capacity(source), source.durationMs() == null ? 30 : 50)).sum();
        int target = input.seconds() == null ? Math.min(defaultUnits, maximum * 10) : input.seconds() * 10;
        int count = input.selection() == AiEditSuggestions.Selection.INCLUDE_ALL
                ? sources.size() : Math.min(sources.size(), Math.max(1, target / 10));
        if (count > target) throw ApiError.invalid("모든 원본을 넣으려면 목표 길이를 늘리거나 구간 고르기를 선택해 주세요.");

        var selected = new ArrayList<EditPlan.Source>(count);
        for (int i = 0; i < count; i++) {
            int index = count == 1 ? sources.size() / 2 : i * (sources.size() - 1) / (count - 1);
            selected.add(sources.get(index));
        }
        int[] lengths = new int[count];
        java.util.Arrays.fill(lengths, 1);
        int remaining = target - count;
        while (remaining > 0) {
            int before = remaining;
            for (int i = 0; i < count && remaining > 0; i++) {
                if (lengths[i] < capacity(selected.get(i))) {
                    lengths[i]++;
                    remaining--;
                }
            }
            if (remaining == before) break;
        }

        var style = input.style();
        var scenes = new ArrayList<EditPlan.Scene>(count);
        var included = new HashSet<UUID>();
        for (int i = 0; i < count; i++) {
            var source = selected.get(i);
            included.add(source.id());
            var motion = style == Style.TRAVEL && source.durationMs() == null ? EditPlan.Motion.ZOOM_IN : EditPlan.Motion.STILL;
            scenes.add(new EditPlan.Scene(source.id(), 0, lengths[i], "", style.tone, motion, style.transition));
        }
        var omissions = sources.stream().filter(source -> !included.contains(source.id()))
                .map(source -> new AiEditSuggestions.Omission(source.id(), "목표 길이에 맞춰 원본 목록에서 구간을 균등하게 골랐습니다."))
                .toList();
        var plan = new EditPlan(input.aspect(), input.quality(), style.fit, style.music, 25, 100, scenes);
        String reason = remaining > 0 ? "원본 동영상 재생 범위까지 사용했습니다."
                : "영상 길이 한도와 원본 재생 범위에 맞춰 장면을 배치했습니다.";
        var suggestion = new AiEditSuggestions.Suggestion(style.title, style.title, plan.durationMs(), reason,
                input.selection(), omissions, List.of(), plan);
        return AiEditSuggestions.validate(suggestion, sources, maximum);
    }

    private static int capacity(EditPlan.Source source) {
        return source.durationMs() == null ? ResourceGuard.MAX_RENDER_SECONDS * 10 : source.durationMs() / 100;
    }
}
