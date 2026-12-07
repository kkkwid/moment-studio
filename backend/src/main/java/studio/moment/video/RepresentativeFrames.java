package studio.moment.video;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Component;

@Component
class RepresentativeFrames {
    private static final int MAX_FRAMES = 8;
    private static final int MAX_EDGE = 384;
    private static final int LONG_VIDEO_MS = 20_000;
    private static final int MAX_EXTRA_PROBES = 8;
    private static final int MIN_VISUAL_DISTANCE = 24;
    private static final int SAMPLE_GRID = 8;
    private static final Duration TIME_LIMIT = Duration.ofSeconds(8);
    record Frame(UUID sourceId, int timeMs, byte[] jpeg) {}
    private record Sample(Frame frame, int[] colors, boolean blank) {}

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
            var selectedSources = new ArrayList<EditPlan.Source>(count);
            var groups = new ArrayList<List<Frame>>(count);
            int total = 0;
            for (int i = 0; i < count && System.nanoTime() < deadline; i++) {
                int index = count == 1 ? 0 : i * (sources.size() - 1) / (count - 1);
                var source = sources.get(index);
                selectedSources.add(source);
                int midpoint = source.durationMs() == null ? 0 : source.durationMs() / 2;
                Frame frame = tryCapture(source, midpoint, deadline);
                groups.add(frame == null ? List.of() : List.of(frame));
                if (frame != null) total++;
            }

            int probes = 0;
            for (int i = 0; i < selectedSources.size() && probes < MAX_EXTRA_PROBES && System.nanoTime() < deadline; i++) {
                var source = selectedSources.get(i);
                if (source.durationMs() == null || source.durationMs() < LONG_VIDEO_MS) continue;
                var baseline = groups.get(i);
                var candidates = new ArrayList<Sample>();
                if (!baseline.isEmpty()) addSample(candidates, baseline.getFirst());
                for (int percentage : List.of(10, 30, 70, 90)) {
                    if (probes >= MAX_EXTRA_PROBES || System.nanoTime() >= deadline) break;
                    probes++;
                    addSample(candidates, tryCapture(source, source.durationMs() * percentage / 100, deadline));
                }
                int available = MAX_FRAMES - total + baseline.size();
                var chosen = diverseFrames(candidates, Math.min(3, available));
                if (!chosen.isEmpty()) {
                    groups.set(i, chosen);
                    total += chosen.size() - baseline.size();
                }
            }
            return groups.stream().flatMap(List::stream).toList();
        } finally {
            slots.release();
        }
    }

    private Frame tryCapture(EditPlan.Source source, int timeMs, long deadline) throws InterruptedException {
        try {
            return capture(source, timeMs, deadline);
        } catch (IOException failure) {
            // A missing or unreadable sample still leaves the other frames available.
            return null;
        }
    }

    private Frame capture(EditPlan.Source source, int timeMs, long deadline) throws IOException, InterruptedException {
        Path input = storage.photo(source.id());
        return new Frame(source.id(), timeMs,
                jpeg(input, source.format(), source.durationMs() != null, timeMs, deadline));
    }

    List<byte[]> forModeration(VideoStorage.Staged staged) throws IOException, InterruptedException {
        long deadline = System.nanoTime() + TIME_LIMIT.toNanos();
        var media = staged.media();
        Integer duration = media.durationMs();
        if (duration == null || duration < 1_000) {
            return List.of(jpeg(staged.path(), media.format(), duration != null, 0, deadline));
        }
        var samples = new ArrayList<byte[]>(5);
        for (int percent : List.of(10, 30, 50, 70, 90)) {
            samples.add(jpeg(staged.path(), media.format(), true, duration * percent / 100, deadline));
        }
        return samples;
    }

    private byte[] jpeg(Path input, String format, boolean video, int timeMs, long deadline)
            throws IOException, InterruptedException {
        if (!Files.isRegularFile(input)) throw new IOException("Source unavailable");
        Path directory = null;
        try {
            if ("heic".equals(format)) {
                directory = Files.createTempDirectory(settings.storage().toAbsolutePath().resolve("staging"), "ai-still-");
                input = inspector.heif(input, directory.resolve("still.jpg"), remaining(deadline), () -> {});
                format = "jpg";
            }
            var args = new ArrayList<>(List.of(settings.ffmpeg(), "-nostdin", "-v", "error", "-filter_threads", "1",
                    "-protocol_whitelist", "file", "-threads", "1", "-max_pixels", Long.toString(ResourceGuard.MAX_PHOTO_PIXELS)));
            if (!video) {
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
            return jpeg;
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

    private static void addSample(List<Sample> candidates, Frame frame) {
        if (frame == null) return;
        try (var input = new ByteArrayInputStream(frame.jpeg())) {
            var image = ImageIO.read(input);
            if (image == null) return;
            int[] colors = new int[SAMPLE_GRID * SAMPLE_GRID * 3];
            int index = 0;
            int darkest = 255;
            int lightest = 0;
            for (int y = 0; y < SAMPLE_GRID; y++) {
                for (int x = 0; x < SAMPLE_GRID; x++) {
                    int rgb = image.getRGB((2 * x + 1) * image.getWidth() / (2 * SAMPLE_GRID),
                            (2 * y + 1) * image.getHeight() / (2 * SAMPLE_GRID));
                    for (int shift = 16; shift >= 0; shift -= 8) {
                        int channel = (rgb >> shift) & 255;
                        colors[index++] = channel;
                        darkest = Math.min(darkest, channel);
                        lightest = Math.max(lightest, channel);
                    }
                }
            }
            candidates.add(new Sample(frame, colors, lightest < 24 || darkest > 235));
        } catch (IOException failure) {
            // A sample that cannot be decoded cannot be compared.
        }
    }

    private static List<Frame> diverseFrames(List<Sample> candidates, int limit) {
        if (limit == 0) return List.of();
        var selected = new ArrayList<Sample>(limit);
        for (int i = 0; i < limit; i++) {
            Sample best = null;
            int bestDistance = MIN_VISUAL_DISTANCE - 1;
            for (Sample candidate : candidates) {
                if (candidate.blank()) continue;
                int distance = selected.stream().mapToInt(anchor -> distance(candidate, anchor)).min().orElse(255);
                if (distance > bestDistance) {
                    best = candidate;
                    bestDistance = distance;
                }
            }
            if (best == null) break;
            selected.add(best);
        }
        return selected.stream().map(Sample::frame).sorted(Comparator.comparingInt(Frame::timeMs)).toList();
    }

    private static int distance(Sample first, Sample second) {
        int total = 0;
        for (int i = 0; i < first.colors().length; i++) {
            total += Math.abs(first.colors()[i] - second.colors()[i]);
        }
        return total / first.colors().length;
    }

    private static Duration remaining(long deadline) throws IOException {
        long nanos = deadline - System.nanoTime();
        if (nanos <= 0) throw new IOException("Frame extraction timed out");
        return Duration.ofNanos(nanos);
    }
}
