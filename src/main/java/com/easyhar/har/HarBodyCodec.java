package com.easyhar.har;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.zip.GZIPInputStream;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/**
 * Turns raw HTTP bodies (as stored by Burp) into HAR text: removes chunked
 * framing and content encodings, then emits either text or base64.
 */
public final class HarBodyCodec {

    /** Brotli is not in the JDK; Burp's CompressionUtils is plugged in here. */
    @FunctionalInterface
    public interface BrotliDecompressor {
        byte[] decompress(byte[] data) throws Exception;
    }

    /** HAR-ready body: text is either the decoded string or base64. */
    public record Rendered(String text, boolean base64) {
    }

    private final BrotliDecompressor brotli;

    public HarBodyCodec(BrotliDecompressor brotli) {
        this.brotli = brotli;
    }

    /**
     * Decoded body.
     *
     * @param data bytes to write (possibly truncated to the requested limit)
     * @param size full decoded size in bytes
     */
    public record Decoded(byte[] data, long size) {

        public boolean truncated() {
            return data.length < size;
        }
    }

    /** Wraps a body without decoding, applying the size limit. */
    public static Decoded raw(byte[] body, long keepLimit) {
        return new Decoded(BodyBytes.cut(body, keepLimit), body.length);
    }

    /**
     * Best-effort decoding that keeps at most {@code keepLimit} bytes (<= 0 = all).
     * On any failure the last successfully decoded bytes are returned.
     */
    public Decoded decode(byte[] body, List<HarModel.Header> headers, long keepLimit) {
        byte[] data = body;
        String te = HarModel.headerValue(headers, "Transfer-Encoding");
        if (te != null && te.toLowerCase(Locale.ROOT).contains("chunked")) {
            try {
                data = BodyBytes.dechunk(data);
            } catch (IOException | RuntimeException ignored) {
                // Burp already removed the framing (or it is truncated) - keep as is.
            }
        }
        String ce = HarModel.headerValue(headers, "Content-Encoding");
        if (ce == null || data.length == 0) {
            return raw(data, keepLimit);
        }
        String[] codings = ce.toLowerCase(Locale.ROOT).split(",");
        try {
            byte[] current = data;
            // Outer encodings need the full intermediate result; only the last stage is streamed.
            for (int i = codings.length - 1; i > 0; i--) {
                Decoded stage = decompress(current, codings[i].trim(), 0);
                current = stage.data();
            }
            return decompress(current, codings[0].trim(), keepLimit);
        } catch (Exception e) {
            return raw(data, keepLimit);
        }
    }

    /** Renders bytes as text when lossless for a textual mime type, base64 otherwise. */
    public static Rendered render(byte[] bytes, String mimeType) {
        if (bytes.length == 0) {
            return new Rendered("", false);
        }
        String mime = mimeType == null ? "" : mimeType.toLowerCase(Locale.ROOT);
        boolean unknown = mime.isBlank();
        if (unknown || isTextual(mime)) {
            Charset charset = charsetOf(mime);
            String text = strictDecode(bytes, charset);
            if (text != null && (!unknown || text.indexOf('\0') < 0)) {
                return new Rendered(text, false);
            }
        }
        return new Rendered(Base64.getEncoder().encodeToString(bytes), true);
    }

    static boolean isTextual(String mime) {
        return mime.startsWith("text/") || mime.contains("json") || mime.contains("xml")
                || mime.contains("javascript") || mime.contains("ecmascript")
                || mime.contains("x-www-form-urlencoded") || mime.contains("graphql")
                || mime.contains("yaml") || mime.contains("csv") || mime.contains("svg")
                || mime.startsWith("multipart/form-data");
    }

    static Charset charsetOf(String mime) {
        for (String part : mime.split(";")) {
            String p = part.trim();
            if (p.startsWith("charset=")) {
                String name = p.substring(8).replace("\"", "").replace("'", "").trim();
                try {
                    return Charset.forName(name);
                } catch (Exception ignored) {
                    break;
                }
            }
        }
        return StandardCharsets.UTF_8;
    }

    private static String strictDecode(byte[] bytes, Charset charset) {
        try {
            return charset.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    private Decoded decompress(byte[] data, String coding, long keepLimit) throws Exception {
        switch (coding) {
            case "", "identity":
                return raw(data, keepLimit);
            case "gzip", "x-gzip":
                return BodyBytes.readAll(new GZIPInputStream(new ByteArrayInputStream(data)), keepLimit);
            case "deflate":
                try {
                    return BodyBytes.readAll(new InflaterInputStream(new ByteArrayInputStream(data)), keepLimit);
                } catch (IOException zlibFailed) {
                    // Some servers send raw deflate without the zlib wrapper.
                    return BodyBytes.readAll(new InflaterInputStream(new ByteArrayInputStream(data), new Inflater(true)), keepLimit);
                }
            case "br":
                if (brotli == null) {
                    throw new IOException("brotli decoder unavailable");
                }
                byte[] out = brotli.decompress(data);
                if (out == null || (out.length == 0 && data.length > 0)) {
                    throw new IOException("brotli decoding produced no output");
                }
                return raw(out, keepLimit);
            default:
                throw new IOException("unsupported content-encoding: " + coding);
        }
    }
}
