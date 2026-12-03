package studio.moment.video;

import java.io.EOFException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import studio.moment.common.ApiError;

final class HeifDimensions {
    private record Box(String type, long payload, long end) {}

    private HeifDimensions() {}

    static void validate(Path path) throws IOException {
        try (var input = FileChannel.open(path)) {
            var meta = find(boxes(input, 0, input.size()), "meta");
            var properties = find(boxes(input, meta.payload() + 4, meta.end()), "iprp");
            var container = find(boxes(input, properties.payload(), properties.end()), "ipco");
            boolean sizeFound = false;
            for (var box : boxes(input, container.payload(), container.end())) {
                if (!box.type().equals("ispe")) continue;
                if (box.end() - box.payload() < 12) throw malformed();
                var dimensions = read(input, box.payload() + 4, 8);
                long width = Integer.toUnsignedLong(dimensions.getInt());
                long height = Integer.toUnsignedLong(dimensions.getInt());
                if (width < 1 || height < 1 || width > 12000 || height > 12000
                        || width * height > ResourceGuard.MAX_PHOTO_PIXELS) {
                    throw new ApiError(422, "PHOTO_DIMENSIONS", "사진 해상도는 2,400만 픽셀 이하여야 합니다.");
                }
                sizeFound = true;
            }
            if (!sizeFound) throw malformed();
        }
    }

    private static List<Box> boxes(FileChannel input, long start, long end) throws IOException {
        if (start > end) throw malformed();
        var entries = new ArrayList<Box>();
        for (long cursor = start; cursor < end; ) {
            if (entries.size() >= 4096 || end - cursor < 8) throw malformed();
            var header = read(input, cursor, 8);
            long size = Integer.toUnsignedLong(header.getInt());
            byte[] type = new byte[4];
            header.get(type);
            int headerSize = 8;
            if (size == 1) {
                if (end - cursor < 16) throw malformed();
                size = read(input, cursor + 8, 8).getLong();
                headerSize = 16;
            } else if (size == 0) {
                size = end - cursor;
            }
            if (size < headerSize || size > end - cursor) throw malformed();
            entries.add(new Box(new String(type, StandardCharsets.US_ASCII), cursor + headerSize, cursor + size));
            cursor += size;
        }
        return entries;
    }

    private static ByteBuffer read(FileChannel input, long offset, int length) throws IOException {
        var buffer = ByteBuffer.allocate(length);
        while (buffer.hasRemaining()) {
            if (input.read(buffer, offset + buffer.position()) <= 0) throw new EOFException();
        }
        return buffer.flip();
    }

    private static Box find(List<Box> boxes, String type) throws IOException {
        for (var box : boxes) if (box.type().equals(type)) return box;
        throw malformed();
    }

    private static IOException malformed() { return new IOException("Invalid HEIF image dimensions"); }
}
