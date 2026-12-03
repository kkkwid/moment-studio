package studio.moment.auth;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import org.springframework.stereotype.Component;
import studio.moment.common.ApiError;

@Component
class AuthRateLimit {
    private record Window(long minute, int count) {}

    private final Cache<String, Window> traffic = Caffeine.newBuilder().maximumSize(50_000)
            .expireAfterWrite(Duration.ofMinutes(2)).build();

    void check(String action, String ip, int limit) {
        long minute = System.currentTimeMillis() / 60_000;
        Window window = traffic.asMap().compute(action + ":" + ip, (key, previous) ->
                new Window(minute, previous == null || previous.minute() != minute ? 1 : Math.min(limit + 1, previous.count() + 1)));
        if (window.count() > limit) {
            throw new ApiError(429, "RATE_LIMITED", "요청이 너무 많습니다. 잠시 후 다시 시도해 주세요.");
        }
    }
}
