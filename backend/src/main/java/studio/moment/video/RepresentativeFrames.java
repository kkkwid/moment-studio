package studio.moment.video;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import org.springframework.stereotype.Component;

@Component
class RepresentativeFrames {
    private static final int MAX_FRAMES = 8;
    private static final int MAX_EDGE = 384;
    private static final Duration TIME_LIMIT = Duration.ofSeconds(8);
    record Frame(UUID sourceId, int timeMs, byte[] jpeg) {}

    private final Semaphore slots = new Semaphore(1);
    private final VideoStorage storage;
    private final SourceInspector inspector;
    private final ResourceGuard.Settings settings;

    RepresentativeFrames(VideoStorage storage, SourceInspector inspector, ResourceGuard.Settings settings) {
        this.storage = storage;
        this.inspector = inspector;
        this.settings = settings;
    }

    List<Frame> capture(List<EditPlan.Source> sources) throws InterruptedException {
        if (!slots.tryAcquire()) return List.of();
        try {
            long deadline = System.nanoTime() + TIME_LIMIT.toNanos();
            int count = Math.min(MAX_FRAMES, sources.size());
            var frames = new ArrayList<Frame>(count);
            for (int i = 0; i < count && System.nanoTime() < deadline; i++) {
                int index = count == 1 ? 0 : i * (sources.size() - 1) / (count - 1);
                try {
                    frames.add(capture(sources.get(index), deadline));
                } catch (IOException failure) {
                    // The source may have expired or the decoder may have failed. Other frames can still be used.
                }
            }
            return frames;
        } finally {
            slots.release();
        }
    }

    private Frame capture(EditPlan.Source source, long deadline) throws IOException, InterruptedException {
        Path input = storage.photo(source.id());
        if (!Files.isRegularFile(input)) throw new IOException("Source unavailable");
        Path directory = null;
        try {
            String format = source.format();
            if ("heic".equals(format)) {
                directory = Files.createTempDirectory(settings.storage().toAbsolutePath().resolve("staging"), "ai-still-");
                input = inspector.heif(input, directory.resolve("still.jpg"), remaining(deadline), () -> {});
                format = "jpg";
            }
            var args = new ArrayList<>(List.of(settings.ffmpeg(), "-nostdin", "-v", "error", "-filter_threads", "1",
                    "-protocol_whitelist", "file", "-threads", "1", "-max_pixels", Long.toString(ResourceGuard.MAX_PHOTO_PIXELS)));
            int timeMs = source.durationMs() == null ? 0 : source.durationMs() / 2;
            if (source.durationMs() == null) {
                args.addAll(List.of("-f", "image2", "-pattern_type", "none", "-c:v", "png".equals(format) ? "png" : "mjpeg"));
            } else {
                args.addAll(SourceInspector.containerInput(format));
                args.addAll(List.of("-ss", BigDecimal.valueOf(timeMs, 3).toPlainString()));
            }
            args.addAll(List.of("-i", input.toString(), "-map", "0:v:0", "-frames:v", "1",
                    "-vf", "scale=" + MAX_EDGE + ":" + MAX_EDGE + ":force_original_aspect_ratio=decrease",
                    "-threads", "1", "-c:v", "mjpeg", "-q:v", "8", "-f", "image2pipe", "pipe:1"));
            byte[] jpeg = MediaProcess.run(args, input.getParent(), remaining(deadline), () -> {});
            if (jpeg.length == 0) throw new IOException("Frame unavailable");
            return new Frame(source.id(), timeMs, jpeg);
        } finally {
            if (directory != null) {
                try (var entries = Files.newDirectoryStream(directory)) {
                    for (var entry : entries) storage.discard(entry);
                } finally {
                    storage.discard(directory);
                }
            }
        }
    }

    private static Duration remaining(long deadline) throws IOException {
        long nanos = deadline - System.nanoTime();
        if (nanos <= 0) throw new IOException("Frame extraction timed out");
        return Duration.ofNanos(nanos);
    }
}
