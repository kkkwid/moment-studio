package studio.moment.video;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.Semaphore;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;
import studio.moment.common.ApiError;

@Component
class ResourceGuard {
    static final long MAX_SHORT_SOURCE_BYTES = 256L * 1024 * 1024;
    static final long MAX_FILE_BYTES = 32L * 1024 * 1024;
    static final int MAX_PROJECT_FILES = 1000;
    static final long MAX_PHOTO_PIXELS = 24_000_000;
    static final int MAX_RENDER_SECONDS = 1800;
    private static final int UPLOAD_SLOTS = 3;

    @Validated
    @ConfigurationProperties("moment.video")
    record Settings(@NotNull Path storage, @Min(1) int minFreeDiskMb, @Min(1) int retentionHours,
                    @NotNull String ffmpeg, @NotNull String ffprobe, @NotNull String heifConvert,
                    @NotNull Path captionFont, @NotNull Duration renderTimeout) {
        @AssertTrue(message = "Render timeout must be positive and no longer than one hour")
        public boolean isRenderTimeoutValid() {
            return renderTimeout != null && !renderTimeout.isNegative() && !renderTimeout.isZero()
                    && renderTimeout.compareTo(Duration.ofHours(1)) <= 0;
        }
    }

    private final Settings settings;
    private long reservedUploadBytes;
    private final Semaphore uploads = new Semaphore(UPLOAD_SLOTS);

    ResourceGuard(Settings settings) { this.settings = settings; }

    synchronized void beginUpload(long contentLength, long maxBytes) {
        if (contentLength > maxBytes) throw fileTooLarge(maxBytes);
        if (!uploads.tryAcquire()) throw new ApiError(429, "UPLOAD_BUSY", "업로드가 많습니다. 잠시 후 다시 시도해 주세요.");
        try {
            requireDisk(reservedUploadBytes + maxBytes);
            reservedUploadBytes += maxBytes;
        } catch (RuntimeException error) {
            uploads.release();
            throw error;
        }
    }

    synchronized void endUpload(long maxBytes) {
        reservedUploadBytes -= maxBytes;
        uploads.release();
    }

    void requireDisk(long extraBytes) {
        try {
            long available = Files.getFileStore(settings.storage()).getUsableSpace();
            if (available < settings.minFreeDiskMb() * 1024L * 1024 + extraBytes) throw diskFull();
        } catch (IOException error) {
            throw diskFull();
        }
    }

    static ApiError diskFull() {
        return new ApiError(507, "STORAGE_UNAVAILABLE", "서버 저장 공간을 사용할 수 없습니다. 잠시 후 다시 시도해 주세요.");
    }

    static ApiError fileTooLarge(long maxBytes) {
        return new ApiError(413, "FILE_TOO_LARGE", "파일당 " + maxBytes / (1024 * 1024) + " MiB까지 업로드할 수 있습니다.");
    }
}
