package studio.moment.video;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Semaphore;
import javax.imageio.ImageIO;
import javax.imageio.stream.FileImageInputStream;
import org.springframework.stereotype.Component;
import studio.moment.common.ApiError;

@Component
class SourceInspector {
    record Metadata(String format, Integer durationMs, boolean audio) {}
    private static final Set<String> HEIF_BRANDS = Set.of("heic", "heix", "hevc", "hevx", "heim", "heis", "mif1", "msf1");
    private static final Set<String> VIDEO_BRANDS = Set.of("qt  ", "isom", "iso2", "iso4", "iso5", "iso6", "mp41", "mp42",
            "avc1", "hvc1", "dash", "M4V ", "MSNV");
    private static final Set<String> CODECS = Set.of("h264", "hevc", "av1", "vp9", "mpeg4", "prores", "mjpeg");
    private static final Duration INSPECT_TIMEOUT = Duration.ofSeconds(20);

    private final ResourceGuard.Settings settings;
    private final ObjectMapper json;
    private final Semaphore heifSlots = new Semaphore(1);

    SourceInspector(ResourceGuard.Settings settings, ObjectMapper json) {
        this.settings = settings;
        this.json = json;
    }

    Metadata inspect(Path file) {
        try (var stream = Files.newInputStream(file)) {
            byte[] signature = stream.readNBytes(64);
            if (signature.length >= 12 && tag(signature, 4).equals("ftyp")) {
                String brand = tag(signature, 8);
                if (HEIF_BRANDS.contains(brand)) {
                    HeifDimensions.validate(file);
                    var directory = Files.createTempDirectory(file.getParent(), "heif-");
                    try {
                        var still = heif(file, directory.resolve("still.jpg"), INSPECT_TIMEOUT, () -> {});
                        checkedImage(still);
                        return new Metadata("heic", null, false);
                    } finally {
                        try (var entries = Files.newDirectoryStream(directory)) {
                            for (var entry : entries) Files.deleteIfExists(entry);
                        }
                        Files.deleteIfExists(directory);
                    }
                }
                if (VIDEO_BRANDS.contains(brand)) return movie(file, brand.equals("qt  ") ? "mov" : "mp4");
                throw invalidSource();
            }
            if (signature.length >= 4 && java.nio.ByteBuffer.wrap(signature).getInt() == 0x1a45dfa3) {
                String format = new String(signature, StandardCharsets.US_ASCII).contains("webm") ? "webm" : "mkv";
                return movie(file, format);
            }
            return new Metadata(checkedImage(file), null, false);
        } catch (IOException | IllegalArgumentException error) {
            throw invalidSource();
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new ApiError(503, "MEDIA_INTERRUPTED", "파일 확인이 중단되었습니다. 다시 시도해 주세요.");
        }
    }

    Path heif(Path source, Path output, Duration timeout, Runnable monitor) throws IOException, InterruptedException {
        if (!heifSlots.tryAcquire(timeout.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS)) {
            throw new IOException("HEIF converter busy");
        }
        try {
            MediaProcess.run(List.of(settings.heifConvert(), "-q", "90", source.toString(), output.toString()),
                    output.getParent(), timeout, monitor);
            if (!Files.isRegularFile(output)) throw new IOException("Single HEIF still required");
            return output;
        } finally {
            heifSlots.release();
        }
    }

    private Metadata movie(Path file, String format) throws IOException, InterruptedException {
        var args = new java.util.ArrayList<>(List.of(settings.ffprobe(), "-v", "error", "-protocol_whitelist", "file"));
        args.addAll(containerInput(format));
        args.addAll(List.of("-show_entries", "stream=codec_type,codec_name,width,height,duration:stream_disposition=attached_pic:format=duration",
                "-of", "json", "-i", file.toString()));
        var output = MediaProcess.run(args, file.getParent(), INSPECT_TIMEOUT, () -> {});
        var metadata = json.readTree(output);
        var streams = metadata.path("streams");
        if (!streams.isArray() || streams.size() > 16) throw invalidSource();
        boolean audio = false;
        int videoStreams = 0;
        double duration = 0;
        for (var stream : streams) {
            switch (stream.path("codec_type").asText()) {
                case "audio" -> audio = true;
                case "video" -> {
                    if (stream.path("disposition").path("attached_pic").asInt() == 1) throw invalidSource();
                    videoStreams++;
                    var width = stream.path("width").asInt();
                    var height = stream.path("height").asInt();
                    if (!CODECS.contains(stream.path("codec_name").asText()) || width < 1 || height < 1
                            || width > 4096 || height > 4096 || (long) width * height > 4096L * 2160) {
                        throw invalidSource();
                    }
                    duration = stream.path("duration").asDouble(
                            metadata.path("format").path("duration").asDouble(0));
                }
                default -> { /* Ignore subtitle and metadata streams. */ }
            }
        }
        if (videoStreams != 1 || !Double.isFinite(duration) || duration < 0.1 || duration > 1800) throw invalidSource();
        return new Metadata(format, (int) Math.floor(duration * 1000), audio);
    }

    static List<String> containerInput(String format) {
        return format.equals("mkv") || format.equals("webm")
                ? List.of("-f", "matroska")
                : List.of("-f", "mov", "-enable_drefs", "0", "-use_absolute_path", "0");
    }

    private static String checkedImage(Path path) throws IOException {
        try (var input = new FileImageInputStream(path.toFile())) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw invalidSource();
            var reader = readers.next();
            try {
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!format.equals("jpeg") && !format.equals("png")) throw invalidSource();
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > 12000 || height > 12000
                        || (long) width * height > ResourceGuard.MAX_PHOTO_PIXELS) {
                    throw new ApiError(422, "PHOTO_DIMENSIONS", "사진 해상도는 2,400만 픽셀 이하여야 합니다.");
                }
                var parameters = reader.getDefaultReadParam();
                parameters.setSourceSubsampling(8, 8, 0, 0);
                reader.read(0, parameters).flush();
                return format;
            } finally {
                reader.dispose();
            }
        }
    }

    private static String tag(byte[] bytes, int index) {
        return new String(bytes, index, 4, StandardCharsets.US_ASCII);
    }

    static ApiError invalidSource() {
        return new ApiError(415, "INVALID_MEDIA", "지원되는 JPG·PNG·HEIC 사진 또는 MP4·MOV·WEBM·MKV 동영상을 선택해 주세요.");
    }
}
