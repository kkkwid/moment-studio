package studio.moment.video;

import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.*;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;
import javax.imageio.ImageIO;
import javax.imageio.stream.FileImageInputStream;
import org.springframework.stereotype.Component;
import studio.moment.common.ApiError;

@Component
class PhotoRenderer {
    private static final int FPS = 25;
    private final VideoStorage storage;
    private final ResourceGuard guard;
    private final ResourceGuard.Settings settings;

    private final SourceInspector inspector;

    PhotoRenderer(VideoStorage storage, ResourceGuard guard, ResourceGuard.Settings settings, SourceInspector inspector) {
        this.inspector = inspector;
        this.storage = storage;
        this.guard = guard;
        this.settings = settings;
    }

    static long reserve(int seconds, long count) {
        return count * 4L * 1024 * 1024 + seconds * 400_000L + 4L * 1024 * 1024;
    }

    record Source(UUID id, String format) {}

    Path render(UUID job, int seconds, VideoJobs.Aspect aspect, List<Source> photos, IntConsumer progress, Runnable checkActive)
            throws IOException, InterruptedException {
        guard.requireDisk(reserve(seconds, photos.size()));
        Path dir = Files.createDirectory(storage.render(job));
        var deadline = System.nanoTime() + settings.renderTimeout().toNanos();
        var manifest = new StringBuilder("ffconcat version 1.0\n");
        for (int i = 0; i < photos.size(); i++) {
            checkActive.run();
            checkDeadline(deadline);
            guard.requireDisk(4L * 1024 * 1024);
            String name = imageName(i);
            var entry = photos.get(i);
            var source = storage.photo(entry.id());
            if (entry.format().equals("heic")) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) throw new ApiError(422, "RENDER_TIMEOUT", "영상 생성 제한 시간을 넘었습니다.");
                source = inspector.heif(source, dir.resolve("heif-" + i + ".jpg"),
                        Duration.ofNanos(remaining), () -> {
                            checkActive.run();
                            guard.requireDisk(0);
                        });
            }
            normalize(source, dir.resolve(name), aspect);
            long end = (i + 1L) * seconds * FPS / photos.size();
            long begin = i * (long) seconds * FPS / photos.size();
            manifest.append("file ").append(name).append("\nduration ")
                    .append(String.format(Locale.ROOT, "%.2f", (end - begin) / (double) FPS)).append('\n');
            progress.accept(i + 1);
        }
        manifest.append("file ").append(imageName(photos.size() - 1)).append('\n');
        Files.writeString(dir.resolve("photos.ffconcat"), manifest);
        var output = dir.resolve("video.mp4");
        var process = new ProcessBuilder(settings.ffmpeg(), "-nostdin", "-hide_banner", "-loglevel", "error",
                "-protocol_whitelist", "file", "-f", "concat", "-safe", "1", "-i", "photos.ffconcat",
                "-an", "-vf", "fps=25,format=yuv420p", "-t", Integer.toString(seconds),
                "-c:v", "libx264", "-threads", "2", "-preset", "veryfast", "-maxrate", "2800k", "-bufsize", "5600k",
                "-movflags", "+faststart", "video.mp4")
                .directory(dir.toFile()).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try {
            while (!process.waitFor(1, TimeUnit.SECONDS)) {
                checkActive.run();
                checkDeadline(deadline);
                guard.requireDisk(0);
            }
            if (process.exitValue() != 0 || !Files.isRegularFile(output) || Files.size(output) == 0) {
                throw new ApiError(422, "FFMPEG_FAILED", "사진을 MP4로 변환하지 못했습니다.");
            }
            return output;
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
            }
        }
    }

    void cleanup(UUID job) {
        Path dir = storage.render(job);
        if (!Files.isDirectory(dir)) return;
        try (var paths = Files.walk(dir)) {
            paths.sorted(Comparator.reverseOrder()).forEach(storage::discard);
        } catch (IOException error) {
            storage.discard(dir);
        }
    }

    private static String imageName(int i) { return "photo-" + i + ".jpg"; }

    private static void checkDeadline(long deadline) throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
        if (System.nanoTime() - deadline >= 0) throw new ApiError(422, "RENDER_TIMEOUT", "영상 생성 제한 시간을 넘었습니다.");
    }

    private static void normalize(Path source, Path target, VideoJobs.Aspect aspect) throws IOException {
        try (var input = new FileImageInputStream(source.toFile())) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("No usable image decoder");
            var reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                int step = Math.max(1, Math.max(width, height) / (2 * Math.max(aspect.width, aspect.height)));
                var params = reader.getDefaultReadParam();
                params.setSourceSubsampling(step, step, 0, 0);
                var image = reader.read(0, params);
                try {
                    var full = new BufferedImage(aspect.width, aspect.height, BufferedImage.TYPE_INT_RGB);
                    double factor = Math.min(aspect.width / (double) image.getWidth(), aspect.height / (double) image.getHeight());
                    int w = Math.max(1, (int) Math.round(image.getWidth() * factor));
                    int h = Math.max(1, (int) Math.round(image.getHeight() * factor));
                    var draw = full.createGraphics();
                    try {
                        draw.setColor(Color.BLACK);
                        draw.fillRect(0, 0, aspect.width, aspect.height);
                        draw.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                        draw.drawImage(image, (aspect.width - w) / 2, (aspect.height - h) / 2, w, h, null);
                    } finally {
                        draw.dispose();
                    }
                    try {
                        if (!ImageIO.write(full, "jpeg", target.toFile())) throw new IOException("No JPEG encoder");
                    } finally {
                        full.flush();
                    }
                } finally {
                    image.flush();
                }
            } finally {
                reader.dispose();
            }
        }
    }
}
