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
import java.util.UUID;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import studio.moment.common.ApiError;
import studio.moment.admin.ServiceSettings;

@Component
class VideoStorage {
    record Staged(Path path, long bytes, String digest, SourceInspector.Metadata media) {}

    private final Path root;
    private final ServiceSettings service;

    private final SourceInspector inspector;

    VideoStorage(ResourceGuard.Settings settings, SourceInspector inspector, ServiceSettings service) throws IOException {
        this.inspector = inspector;
        this.service = service;
        root = settings.storage().toAbsolutePath().normalize();
        Files.createDirectories(root.resolve("photos"));
        Files.createDirectories(root.resolve("staging"));
        Files.createDirectories(root.resolve("outputs"));
        Files.createDirectories(root.resolve("renders"));
        Files.createDirectories(root.resolve("prompt-clips"));
    }

    Path photo(UUID id) { return root.resolve("photos").resolve(id.toString()); }
    Path output(UUID id) { return root.resolve("outputs").resolve(id + ".mp4"); }
    Path render(UUID id) { return root.resolve("renders").resolve(id.toString()); }
    Path promptClips(UUID id) { return root.resolve("prompt-clips").resolve(id.toString()); }
    Instant expiry() { return Instant.now().plus(service.retentionHours(), ChronoUnit.HOURS); }

    Staged stage(InputStream input, long maxBytes) {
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
                    if (bytes > maxBytes) throw ResourceGuard.fileTooLarge(maxBytes);
                    output.write(buffer, 0, count);
                }
            }
            if (bytes == 0) throw SourceInspector.invalidSource();
            return new Staged(path, bytes, HexFormat.of().formatHex(digest.digest()), inspector.inspect(path));
        } catch (RuntimeException | IOException | NoSuchAlgorithmException error) {
            discard(path);
            if (error instanceof ApiError api) throw api;
            throw ResourceGuard.diskFull();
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

}
