package studio.moment.video;

import java.util.Arrays;
import java.util.List;
import studio.moment.common.ApiError;

final class AutomaticDuration {
    private AutomaticDuration() {}

    static int preferred(EditPlan.Source source) {
        return source.durationMs() == null ? 30 : source.durationMs() / 100;
    }

    static int[] distribute(List<EditPlan.Source> sources, int target) {
        if (sources.isEmpty()) throw ApiError.invalid("사진이나 동영상을 한 개 이상 등록해 주세요.");
        if (sources.size() > target) throw ApiError.invalid("현재 길이 한도에 맞게 원본 수를 줄여 주세요.");
        int[] limits = sources.stream().mapToInt(AutomaticDuration::preferred).toArray();
        int[] lengths = new int[limits.length];
        Arrays.fill(lengths, 1);
        int remaining = target - lengths.length;
        while (remaining > 0) {
            int before = remaining;
            for (int i = 0; i < lengths.length && remaining > 0; i++) {
                if (lengths[i] < limits[i]) {
                    lengths[i]++;
                    remaining--;
                }
            }
            if (remaining == before) break;
        }
        return lengths;
    }
}
