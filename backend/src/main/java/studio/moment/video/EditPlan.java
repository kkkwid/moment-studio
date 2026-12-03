package studio.moment.video;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.UUID;
import studio.moment.common.ApiError;

record EditPlan(@NotNull VideoJobs.Aspect aspect, @NotNull Quality quality, @NotNull Fit fit,
                @NotNull Music music, @Min(0) @Max(100) int musicVolume, @Min(0) @Max(100) int originalVolume,
                @NotEmpty @Size(max = ResourceGuard.MAX_PROJECT_FILES) List<@NotNull @Valid Scene> scenes) {
    enum Quality { HD, FHD }
    enum Fit { FIT, CROP, BLUR }
    enum Music { NONE, AMBIENT, PULSE }
    enum Tone { ORIGINAL, WARM, COOL, MONO }
    enum Motion { STILL, ZOOM_IN, ZOOM_OUT, PAN }
    enum Transition { CUT, FADE }
    record Scene(@NotNull UUID sourceId, @Min(0) @Max(18000) int start,
                 @Min(1) @Max(18000) int length, @NotNull @Size(max = 200) String caption,
                 @NotNull Tone tone, @NotNull Motion motion, @NotNull Transition transition) {}
    record Source(UUID id, String label, String format, Integer durationMs, boolean audio) {}

    int durationMs() {
        return scenes.stream().mapToInt(Scene::length).sum() * 100;
    }

    int width() { return quality == Quality.FHD ? aspect.width * 3 / 2 : aspect.width; }
    int height() { return quality == Quality.FHD ? aspect.height * 3 / 2 : aspect.height; }

    void validateSources(List<Source> sources) {
        var byId = new java.util.HashMap<UUID, Source>();
        sources.forEach(source -> byId.put(source.id(), source));
        if (durationMs() > ResourceGuard.MAX_RENDER_SECONDS * 1000) {
            throw ApiError.invalid("편집 영상의 총 길이는 1,800초 이하여야 합니다.");
        }
        for (var scene : scenes) {
            var source = byId.get(scene.sourceId());
            if (source == null) throw new ApiError(422, "SOURCE_UNAVAILABLE", "원본이 만료됐거나 이 프로젝트에 없습니다.");
            if (scene.caption().codePoints().anyMatch(ch -> Character.isISOControl(ch) && ch != '\n')) {
                throw ApiError.invalid("자막에 인쇄할 수 없는 문자가 포함되어 있습니다.");
            }
            if (source.durationMs() == null) {
                if (scene.start() != 0) throw ApiError.invalid("사진 장면은 시작 위치를 지정할 수 없습니다.");
            } else {
                if ((scene.start() + scene.length()) * 100 > source.durationMs()) {
                    throw ApiError.invalid("동영상 장면의 시작 위치와 길이를 원본 범위에 맞춰 주세요.");
                }
                if (scene.motion() != Motion.STILL) throw ApiError.invalid("확대·이동 효과는 사진 장면에 적용할 수 있습니다.");
            }
        }
    }

    String encode(ObjectMapper json) {
        try {
            return json.writeValueAsString(this);
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("Could not store edit plan", error);
        }
    }

    static EditPlan decode(ObjectMapper json, String document) {
        try {
            return json.readValue(document, EditPlan.class);
        } catch (JsonProcessingException error) {
            throw new IllegalStateException("Could not read stored edit plan", error);
        }
    }
}
