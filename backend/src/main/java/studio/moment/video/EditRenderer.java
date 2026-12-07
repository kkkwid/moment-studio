package studio.moment.video;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.IntConsumer;
import org.springframework.stereotype.Component;
import studio.moment.common.ApiError;

@Component
class EditRenderer {
    static final int FPS = 30;
    private final VideoStorage storage;
    private final ResourceGuard guard;
    private final ResourceGuard.Settings settings;
    private final SourceInspector inspector;

    EditRenderer(VideoStorage storage, ResourceGuard guard, ResourceGuard.Settings settings, SourceInspector inspector) {
        this.storage = storage;
        this.guard = guard;
        this.settings = settings;
        this.inspector = inspector;
    }

    static long reserve(EditPlan plan) {
        long perSecond = plan.quality() == EditPlan.Quality.FHD ? 2_400_000 : 1_400_000;
        return (plan.durationMs() + 999L) / 1000 * perSecond + 80L * 1024 * 1024;
    }

    Path render(UUID job, EditPlan plan, List<EditPlan.Source> sources, IntConsumer progress, Runnable checkActive)
            throws IOException, InterruptedException {
        return render(job, plan, sources, storage::photo, progress, checkActive);
    }

    Path render(UUID job, EditPlan plan, List<EditPlan.Source> sources, Function<UUID, Path> inputPath,
                IntConsumer progress, Runnable checkActive) throws IOException, InterruptedException {
        guard.requireDisk(reserve(plan));
        plan.validateSources(sources);
        Runnable monitor = () -> {
            checkActive.run();
            checkDisk();
        };
        var directory = Files.createDirectory(storage.render(job));
        long deadline = System.nanoTime() + settings.renderTimeout().toNanos();
        if (plan.scenes().stream().anyMatch(scene -> !scene.caption().isBlank())) {
            if (!Files.isRegularFile(settings.captionFont())) {
                throw new ApiError(503, "CAPTION_FONT_UNAVAILABLE", "한글 자막 글꼴을 사용할 수 없습니다.");
            }
            Files.copy(settings.captionFont(), directory.resolve("caption-font.ttc"));
        }
        var files = new HashMap<UUID, EditPlan.Source>();
        sources.forEach(source -> files.put(source.id(), source));
        var concat = new StringBuilder("ffconcat version 1.0\n");
        for (int i = 0; i < plan.scenes().size(); i++) {
            checkActive.run();
            var scene = plan.scenes().get(i);
            String name = "scene-" + i;
            var sceneDir = Files.createDirectory(directory.resolve(name));
            segment(plan, scene, files.get(scene.sourceId()), inputPath.apply(scene.sourceId()), sceneDir, deadline, monitor);
            progress.accept(i + 1);
            concat.append("file ").append(name).append("/clip.mkv\nduration ")
                    .append(seconds(scene.length())).append('\n');
        }
        Files.writeString(directory.resolve("clips.ffconcat"), concat);
        assemble(plan, directory, deadline, monitor);
        return directory.resolve("video.mp4");
    }

    private void segment(EditPlan plan, EditPlan.Scene scene, EditPlan.Source source, Path input, Path dir, long deadline, Runnable monitor)
            throws IOException, InterruptedException {
        var args = ffmpeg();
        boolean photo = source.durationMs() == null;
        boolean originalAudio = !photo && source.audio() && plan.originalVolume() > 0;
        boolean heif = source.format().equals("heic");
        if (heif) input = inspector.heif(input, dir.resolve("still.jpg"), remaining(deadline), monitor);
        if (photo) {
            args.addAll(List.of("-f", "image2", "-pattern_type", "none", "-framerate", String.valueOf(FPS),
                    "-c:v", source.format().equals("png") ? "png" : "mjpeg"));
        } else {
            args.addAll(List.of("-ss", seconds(scene.start())));
            args.addAll(SourceInspector.containerInput(source.format()));
        }
        args.addAll(List.of("-threads", "2", "-max_pixels", String.valueOf(ResourceGuard.MAX_PHOTO_PIXELS),
                "-protocol_whitelist", "file", "-i", input.toString()));
        if (!originalAudio) args.addAll(List.of("-f", "lavfi", "-i", "anullsrc=r=48000:cl=stereo"));
        if (!scene.caption().isBlank()) {
            Files.writeString(dir.resolve("caption.txt"), wrap(scene.caption(), Math.max(16, plan.width() / fontSize(plan) - 3)));
        }
        args.addAll(List.of("-filter_complex", videoFilter(plan, scene, photo), "-map", "[out]",
                "-map", originalAudio ? "0:a:0" : "1:a:0",
                "-af", originalAudio ? "volume=" + unit(plan.originalVolume()) + ",apad" : "anull",
                "-t", seconds(scene.length()), "-map_metadata", "-1", "-map_chapters", "-1",
                "-c:v", "libx264", "-threads", "2", "-preset", "veryfast", "-crf", "22",
                "-maxrate", plan.quality() == EditPlan.Quality.FHD ? "7000k" : "3600k",
                "-bufsize", plan.quality() == EditPlan.Quality.FHD ? "14000k" : "7200k",
                "-c:a", "pcm_s16le", "-ar", "48000", "-ac", "2", "clip.mkv"));
        run(args, dir, deadline, monitor);
        if (heif) storage.discard(input);
    }

    private void assemble(EditPlan plan, Path dir, long deadline, Runnable monitor) throws IOException, InterruptedException {
        var args = ffmpeg();
        args.addAll(List.of("-protocol_whitelist", "file", "-f", "concat", "-safe", "1", "-i", "clips.ffconcat"));
        boolean mix = plan.music() != EditPlan.Music.NONE && plan.musicVolume() > 0;
        if (mix) {
            String name = plan.music().name().toLowerCase(Locale.ROOT);
            try (var track = EditRenderer.class.getResourceAsStream("/audio/" + name + ".ogg")) {
                if (track == null) throw new IOException("Built-in soundtrack not found");
                Files.copy(track, dir.resolve("music.ogg"));
            }
            args.addAll(List.of("-stream_loop", "-1", "-protocol_whitelist", "file", "-i", "music.ogg",
                    "-filter_complex", "[1:a]volume=" + unit(plan.musicVolume()) + "[music];"
                            + "[0:a][music]amix=inputs=2:duration=first:normalize=0,alimiter=limit=0.94[audio]"));
        }
        args.addAll(List.of("-map", "0:v:0", "-map", mix ? "[audio]" : "0:a:0", "-t", seconds(plan.durationMs() / 100),
                "-c:v", "copy", "-c:a", "aac", "-b:a", "160k", "-ar", "48000", "-ac", "2",
                "-movflags", "+faststart", "video.mp4"));
        run(args, dir, deadline, monitor);
        if (Files.size(dir.resolve("video.mp4")) == 0) throw new IOException("Empty video");
    }

    private static String videoFilter(EditPlan plan, EditPlan.Scene scene, boolean photo) {
        int w = plan.width();
        int h = plan.height();
        String size = w + ":" + h;
        String fit = "scale=" + size + ":force_original_aspect_ratio=decrease:force_divisible_by=2";
        String crop = "scale=" + size + ":force_original_aspect_ratio=increase:force_divisible_by=2,crop=" + size;
        var filter = new StringBuilder("[0:v:0]");
        switch (plan.fit()) {
            case FIT -> filter.append(fit).append(",pad=").append(size)
                    .append(":(ow-iw)/2:(oh-ih)/2:color=black,");
            case CROP -> filter.append(crop).append(',');
            case BLUR -> filter.append("split=2[sharp][blur];[blur]").append(crop)
                    .append(",boxblur=14:2[background];[sharp]").append(fit)
                    .append("[front];[background][front]overlay=(W-w)/2:(H-h)/2,");
        }
        filter.append("setsar=1,");
        if (photo) {
            filter.append("loop=loop=-1:size=1:start=0,setpts=N/(").append(FPS).append("*TB),");
            appendMotion(filter, scene, w, h);
        } else {
            filter.append("fps=").append(FPS).append(",tpad=stop_mode=clone:stop_duration=")
                    .append(seconds(scene.length())).append(',');
        }
        switch (scene.tone()) {
            case ORIGINAL -> { }
            case WARM -> filter.append("eq=saturation=1.13,colorbalance=rs=0.07:bs=-0.06,");
            case COOL -> filter.append("eq=saturation=1.07,colorbalance=rs=-0.05:bs=0.08,");
            case MONO -> filter.append("hue=s=0,");
        }
        if (scene.transition() == EditPlan.Transition.FADE) {
            double length = scene.length() / 10.0;
            double fade = Math.min(0.35, length / 3);
            filter.append(String.format(Locale.ROOT, "fade=t=in:d=%.3f,fade=t=out:st=%.3f:d=%.3f,", fade, length - fade, fade));
        }
        if (!scene.caption().isBlank()) {
            filter.append("drawtext=fontfile=../caption-font.ttc:textfile=caption.txt:expansion=none:fontcolor=white:box=1:")
                    .append("boxcolor=black@0.62:boxborderw=12:line_spacing=8:fontsize=").append(fontSize(plan))
                    .append(":x=(w-tw)/2:y=h-th-h*0.10,");
        }
        return filter.append("format=yuv420p[out]").toString();
    }

    private static void appendMotion(StringBuilder filter, EditPlan.Scene scene, int w, int h) {
        int last = scene.length() * FPS / 10 - 1;
        String zoom = switch (scene.motion()) {
            case STILL -> null;
            case ZOOM_IN -> "1+0.15*on/" + last;
            case ZOOM_OUT -> "1.15-0.15*on/" + last;
            case PAN -> "1.12";
        };
        if (zoom == null) return;
        String x = scene.motion() == EditPlan.Motion.PAN ? "(iw-iw/zoom)*on/" + last : "(iw-iw/zoom)/2";
        filter.append("zoompan=z='").append(zoom).append("':x='").append(x)
                .append("':y='(ih-ih/zoom)/2':d=1:fps=").append(FPS).append(":s=").append(w).append('x').append(h).append(',');
    }

    private static int fontSize(EditPlan plan) { return Math.max(30, Math.min(plan.width(), plan.height()) / 21); }

    private static String wrap(String caption, int width) {
        var wrapped = new StringBuilder();
        int column = 0;
        for (int codepoint : caption.codePoints().toArray()) {
            if (codepoint == '\n' || column == width) {
                wrapped.append('\n');
                column = 0;
                if (codepoint == '\n') continue;
            }
            wrapped.appendCodePoint(codepoint);
            column++;
        }
        return wrapped.toString();
    }

    private ArrayList<String> ffmpeg() {
        return new ArrayList<>(List.of(settings.ffmpeg(), "-nostdin", "-hide_banner", "-loglevel", "error",
                "-filter_complex_threads", "1"));
    }

    private void run(List<String> args, Path dir, long deadline, Runnable monitor) throws IOException, InterruptedException {
        try {
            MediaProcess.run(args, dir, remaining(deadline), monitor);
        } catch (IOException error) {
            remaining(deadline);
            throw error;
        }
    }

    private void checkDisk() { guard.requireDisk(0); }

    private static Duration remaining(long deadline) {
        long nanos = deadline - System.nanoTime();
        if (nanos <= 0) throw new ApiError(422, "RENDER_TIMEOUT", "영상 생성 제한 시간을 넘었습니다.");
        return Duration.ofNanos(nanos);
    }

    private static String seconds(int tenths) { return String.format(Locale.ROOT, "%d.%d", tenths / 10, tenths % 10); }
    private static String unit(int percent) { return String.format(Locale.ROOT, "%.2f", percent / 100.0); }
}
