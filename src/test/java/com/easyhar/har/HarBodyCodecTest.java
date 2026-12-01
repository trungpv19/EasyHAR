package com.easyhar.har;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HarBodyCodecTest {

    private final HarBodyCodec codec = new HarBodyCodec(data -> new byte[]{'b', 'r'});

    private static List<HarModel.Header> headers(String... nv) {
        HarModel.Header[] out = new HarModel.Header[nv.length / 2];
        for (int i = 0; i < nv.length; i += 2) {
            out[i / 2] = new HarModel.Header(nv[i], nv[i + 1]);
        }
        return List.of(out);
    }

    private static byte[] gzip(byte[] data) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(bos)) {
            gz.write(data);
        }
        return bos.toByteArray();
    }

    @Test
    void decodesGzip() throws Exception {
        byte[] plain = "hello gzip".getBytes(StandardCharsets.UTF_8);
        assertArrayEquals(plain, codec.decode(gzip(plain), headers("Content-Encoding", "gzip"), 0).data());
    }

    @Test
    void decodesZlibDeflate() throws Exception {
        byte[] plain = "hello deflate".getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (DeflaterOutputStream d = new DeflaterOutputStream(bos)) {
            d.write(plain);
        }
        assertArrayEquals(plain, codec.decode(bos.toByteArray(), headers("Content-Encoding", "deflate"), 0).data());
    }

    @Test
    void delegatesBrotli() {
        assertArrayEquals(new byte[]{'b', 'r'}, codec.decode(new byte[]{1, 2}, headers("content-encoding", "br"), 0).data());
    }

    @Test
    void dechunksThenGunzips() throws Exception {
        byte[] gz = gzip("chunked+gzip".getBytes(StandardCharsets.UTF_8));
        ByteArrayOutputStream chunked = new ByteArrayOutputStream();
        chunked.write((Integer.toHexString(5) + ";ext=1\r\n").getBytes(StandardCharsets.US_ASCII));
        chunked.write(gz, 0, 5);
        chunked.write(("\r\n" + Integer.toHexString(gz.length - 5) + "\r\n").getBytes(StandardCharsets.US_ASCII));
        chunked.write(gz, 5, gz.length - 5);
        chunked.write("\r\n0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
        byte[] out = codec.decode(chunked.toByteArray(),
                headers("Transfer-Encoding", "chunked", "Content-Encoding", "gzip"), 0).data();
        assertEquals("chunked+gzip", new String(out, StandardCharsets.UTF_8));
    }

    @Test
    void keepsBodyWhenAlreadyDechunkedOrCorrupt() {
        byte[] raw = "{\"already\":\"plain\"}".getBytes(StandardCharsets.UTF_8);
        assertArrayEquals(raw, codec.decode(raw, headers("Transfer-Encoding", "chunked", "Content-Encoding", "gzip"), 0).data());
    }

    @Test
    void rendersUtf8TextAndCharset() {
        HarBodyCodec.Rendered r = HarBodyCodec.render("xin chào".getBytes(StandardCharsets.UTF_8), "text/html");
        assertFalse(r.base64());
        assertEquals("xin chào", r.text());

        byte[] latin = "café".getBytes(StandardCharsets.ISO_8859_1);
        assertEquals("café", HarBodyCodec.render(latin, "text/plain; charset=ISO-8859-1").text());
    }

    @Test
    void rendersBinaryAsBase64() {
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 0, 1, 2};
        HarBodyCodec.Rendered r = HarBodyCodec.render(png, "image/png");
        assertTrue(r.base64());
        assertArrayEquals(png, Base64.getDecoder().decode(r.text()));

        HarBodyCodec.Rendered invalidUtf8 = HarBodyCodec.render(new byte[]{(byte) 0xff, (byte) 0xfe}, "application/json");
        assertTrue(invalidUtf8.base64());

        assertTrue(HarBodyCodec.render(new byte[]{'a', 0, 'b'}, "").base64());
    }

    @Test
    void streamingTruncationKeepsFullSizeAndUtf8Boundary() throws Exception {
        byte[] plain = "aaàbbb".getBytes(StandardCharsets.UTF_8); // 'à' is 2 bytes at index 2-3
        HarBodyCodec.Decoded d = codec.decode(gzip(plain), headers("Content-Encoding", "gzip"), 3);
        assertEquals(plain.length, d.size());
        assertTrue(d.truncated());
        assertEquals("aa", new String(d.data(), StandardCharsets.UTF_8));

        HarBodyCodec.Decoded raw = HarBodyCodec.raw(plain, 3);
        assertEquals("aa", new String(raw.data(), StandardCharsets.UTF_8));
        assertEquals(plain.length, raw.size());
    }

    @Test
    void emptyBrotliOutputFallsBackToRawBytes() {
        HarBodyCodec emptyBrotli = new HarBodyCodec(data -> new byte[0]);
        byte[] compressed = {1, 2, 3};
        HarBodyCodec.Decoded d = emptyBrotli.decode(compressed, headers("Content-Encoding", "br"), 0);
        assertArrayEquals(compressed, d.data());
    }
}
