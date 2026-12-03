package studio.moment.common;

import java.util.Map;

public class ApiError extends RuntimeException {
    private final int status;
    private final String code;

    public ApiError(int status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public int status() { return status; }

    public Map<String, String> body() {
        return Map.of("code", code, "message", getMessage());
    }

    public static ApiError unauthorized() {
        return new ApiError(401, "INVALID_SESSION", "다시 로그인해 주세요.");
    }

    public static ApiError forbidden() {
        return new ApiError(403, "FORBIDDEN", "이 작업을 수행할 권한이 없습니다.");
    }

    public static ApiError invalid(String message) {
        return new ApiError(400, "INVALID_REQUEST", message);
    }
}
