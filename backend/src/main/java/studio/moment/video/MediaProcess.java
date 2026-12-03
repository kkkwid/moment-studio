package studio.moment.video;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

final class MediaProcess {
    private static final int OUTPUT_LIMIT = 65_536;

    private MediaProcess() {}

    static byte[] run(List<String> args, Path directory, Duration timeout, Runnable monitor)
            throws IOException, InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        var process = new ProcessBuilder(args).directory(directory.toFile())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try {
            process.getOutputStream().close();
            var output = new FutureTask<>(() -> {
                try (var input = process.getInputStream()) {
                    return input.readNBytes(OUTPUT_LIMIT + 1);
                }
            });
            Thread.ofVirtual().start(output);
            while (!process.waitFor(250, TimeUnit.MILLISECONDS)) {
                if (System.nanoTime() - deadline >= 0) throw new IOException("Media process timed out");
                if (output.state() == java.util.concurrent.Future.State.SUCCESS && output.resultNow().length > OUTPUT_LIMIT) {
                    throw new IOException("Media metadata exceeds output limit");
                }
                monitor.run();
            }
            byte[] bytes;
            try {
                bytes = output.get(2, TimeUnit.SECONDS);
            } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException error) {
                throw new IOException("Could not read media process output", error);
            }
            if (process.exitValue() != 0 || bytes.length > OUTPUT_LIMIT) {
                throw new IOException("Media process failed (status " + process.exitValue() + ")");
            }
            return bytes;
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
            }
        }
    }
}
