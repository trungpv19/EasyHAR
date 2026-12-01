package com.easyhar.har;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Low-level byte helpers for HTTP bodies: chunked framing, bounded reads, UTF-8 safe truncation. */
final class BodyBytes {

    static final int MAX_DECOMPRESSED = 256 * 1024 * 1024;
    private static final long MAX_COUNTED = 1L << 30;

    private BodyBytes() {
    }

    /** Keeps up to keepLimit bytes (or MAX_DECOMPRESSED when unlimited) while counting the full size. */
    static HarBodyCodec.Decoded readAll(InputStream in, long keepLimit) throws IOException {
        long keep = keepLimit > 0 ? Math.min(keepLimit, MAX_DECOMPRESSED) : MAX_DECOMPRESSED;
        long buffered = keep + 1; // one extra byte lets cut() see the next UTF-8 boundary
        try (in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16 * 1024];
            long total = 0;
            int n;
            while ((n = in.read(buf)) != -1) {
                int room = (int) Math.max(0, Math.min(n, buffered - total));
                out.write(buf, 0, room);
                total += n;
                if (total > MAX_COUNTED) {
                    break; // decompression bomb guard: stop counting
                }
                if (keepLimit <= 0 && total > MAX_DECOMPRESSED) {
                    throw new IOException("decompressed body too large");
                }
            }
            byte[] kept = out.toByteArray();
            return new HarBodyCodec.Decoded(cut(kept, keep), total);
        }
    }

    /** Truncates to limit bytes without splitting a UTF-8 multi-byte sequence. */
    static byte[] cut(byte[] data, long limit) {
        if (limit <= 0 || data.length <= limit) {
            return data;
        }
        int end = (int) limit;
        int min = Math.max(0, end - 3);
        while (end > min && (data[end] & 0xC0) == 0x80) {
            end--;
        }
        return Arrays.copyOf(data, end);
    }

    static byte[] dechunk(byte[] data) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(data.length);
        int pos = 0;
        while (true) {
            int lineEnd = indexOfCrlf(data, pos);
            if (lineEnd < 0) {
                throw new IOException("missing chunk size line");
            }
            String sizeLine = new String(data, pos, lineEnd - pos, StandardCharsets.US_ASCII);
            int semi = sizeLine.indexOf(';');
            int size = Integer.parseInt((semi >= 0 ? sizeLine.substring(0, semi) : sizeLine).trim(), 16);
            pos = lineEnd + 2;
            if (size == 0) {
                return out.toByteArray();
            }
            if (size < 0 || pos + size > data.length) {
                throw new IOException("chunk exceeds body");
            }
            out.write(data, pos, size);
            pos += size;
            if (pos + 2 > data.length || data[pos] != '\r' || data[pos + 1] != '\n') {
                throw new IOException("missing chunk terminator");
            }
            pos += 2;
        }
    }

    private static int indexOfCrlf(byte[] data, int from) {
        for (int i = from; i < data.length - 1; i++) {
            if (data[i] == '\r' && data[i + 1] == '\n') {
                return i;
            }
        }
        return -1;
    }
}
