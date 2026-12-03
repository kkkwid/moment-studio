package studio.moment.video;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.*;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.FileImageInputStream;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import studio.moment.common.ApiError;

@Component
class VideoStorage {
    record Staged(Path path, long bytes, String digest, String format) {}

    private final Path root;
    private final ResourceGuard.Settings settings;

    VideoStorage(ResourceGuard.Settings settings) throws IOException {
        this.settings = settings;
        root = settings.storage().toAbsolutePath().normalize();
        Files.createDirectories(root.resolve("photos"));
        Files.createDirectories(root.resolve("staging"));
        Files.createDirectories(root.resolve("outputs"));
        Files.createDirectories(root.resolve("renders"));
    }

    Path photo(UUID id) { return root.resolve("photos").resolve(id.toString()); }
    Path output(UUID id) { return root.resolve("outputs").resolve(id + ".mp4"); }
    Path render(UUID id) { return root.resolve("renders").resolve(id.toString()); }
    Instant expiry() { return Instant.now().plus(settings.retentionHours(), ChronoUnit.HOURS); }

    Staged stage(InputStream input) {
        Path path;
        try {
            path = Files.createTempFile(root.resolve("staging"), "photo-", ".part");
        } catch (IOException error) {
            throw ResourceGuard.diskFull();
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            long bytes = 0;
            var stream = new DigestInputStream(input, digest);
            try (var output = Files.newOutputStream(path)) {
                byte[] buffer = new byte[64 * 1024];
                int count;
                while ((count = stream.read(buffer)) != -1) {
                    bytes += count;
                    if (bytes > ResourceGuard.MAX_FILE_BYTES) throw ResourceGuard.fileTooLarge();
                    output.write(buffer, 0, count);
                }
            }
            if (bytes == 0) throw invalidPhoto();
            return new Staged(path, bytes, HexFormat.of().formatHex(digest.digest()), inspect(path));
        } catch (RuntimeException | IOException | NoSuchAlgorithmException error) {
            discard(path);
            if (error instanceof ApiError api) throw api;
            throw ResourceGuard.diskFull();
        }
    }

    private String inspect(Path path) {
        try (var input = new FileImageInputStream(path.toFile())) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw invalidPhoto();
            ImageReader reader = readers.next();
            try {
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!format.equals("jpeg") && !format.equals("png")) throw invalidPhoto();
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
        } catch (IOException | IllegalArgumentException error) {
            throw invalidPhoto();
        }
    }

    void move(Path from, Path to) {
        try {
            Files.move(from, to, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException error) {
            throw ResourceGuard.diskFull();
        }
    }

    boolean discard(Path path) {
        try {
            Files.deleteIfExists(path);
            return true;
        } catch (IOException error) {
            LoggerFactory.getLogger(VideoStorage.class).warn("Could not remove a stored file");
            return false;
        }
    }

    private static ApiError invalidPhoto() {
        return new ApiError(415, "INVALID_PHOTO", "열 수 있는 JPG 또는 PNG 사진을 선택해 주세요.");
    }
}
