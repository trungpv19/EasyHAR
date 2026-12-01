package com.easyhar.har;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HarFileExporterTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private static HarModel.Entry sampleEntry() {
        HarModel.Request req = new HarModel.Request("POST", "https://api.x.test/login?next=%2Fhome", "HTTP/1.1",
                List.of(new HarModel.Header("Host", "api.x.test"),
                        new HarModel.Header("Content-Type", "application/x-www-form-urlencoded"),
                        new HarModel.Header("Cookie", "a=1")),
                "user=admin&pass=p%40ss".getBytes(StandardCharsets.UTF_8), 120);
        HarModel.Response resp = new HarModel.Response(302, "Found", "HTTP/1.1",
                List.of(new HarModel.Header("Location", "/home"),
                        new HarModel.Header("Set-Cookie", "sid=xyz; HttpOnly"),
                        new HarModel.Header("Content-Type", "text/html; charset=utf-8")),
                "<a href=/home>moved</a>".getBytes(StandardCharsets.UTF_8), 90);
        return new HarModel.Entry(req, resp, ZonedDateTime.parse("2026-12-01T10:00:00.123+07:00"),
                40, 5, "10.0.0.1", "login flow", "Red", "Proxy", 7);
    }

    @Test
    void exportsValidHar(@TempDir Path dir) throws Exception {
        HarModel.Entry noResponse = new HarModel.Entry(new HarModel.Request("GET", "https://x.test/", "HTTP/2",
                List.of(), new byte[0], 30), null, null, -1, -1, null, null, null, "Repeater", -1);
        List<Supplier<HarModel.Entry>> entries = List.of(HarFileExporterTest::sampleEntry, () -> noResponse,
                () -> { throw new IllegalStateException("broken item"); });

        HarFileExporter exporter = new HarFileExporter(
                new HarEntryWriter(new HarBodyCodec(null), HarExportOptions.defaults()), true);
        Path target = dir.resolve("out.har");
        HarFileExporter.Result result = exporter.export(target, entries, i -> { }, () -> false);

        assertEquals(2, result.written());
        assertEquals(1, result.failed());
        try (var files = Files.list(dir)) {
            assertEquals(1, files.count(), "temp file must be cleaned up");
        }

        JsonNode log = JSON.readTree(target.toFile()).get("log");
        assertEquals("1.2", log.get("version").asText());
        assertEquals("EasyHar", log.at("/creator/name").asText());
        JsonNode e = log.get("entries").get(0);
        assertEquals("2026-12-01T10:00:00.123+07:00", e.get("startedDateTime").asText());
        assertEquals(45, e.get("time").asInt());
        assertEquals("/home", e.at("/request/queryString/0/value").asText());
        assertEquals("p@ss", e.at("/request/postData/params/1/value").asText());
        assertEquals("a", e.at("/request/cookies/0/name").asText());
        assertEquals(302, e.at("/response/status").asInt());
        assertEquals("/home", e.at("/response/redirectURL").asText());
        assertTrue(e.at("/response/cookies/0/httpOnly").asBoolean());
        assertEquals("<a href=/home>moved</a>", e.at("/response/content/text").asText());
        assertEquals(40, e.at("/timings/wait").asInt());
        assertEquals("10.0.0.1", e.get("serverIPAddress").asText());
        assertEquals("login flow", e.get("comment").asText());
        assertEquals(7, e.get("_burpId").asInt());

        JsonNode e2 = log.get("entries").get(1);
        assertEquals(0, e2.at("/response/status").asInt());
        assertFalse(e2.get("request").has("postData"));
        assertTrue(e2.has("startedDateTime"));
    }

    @Test
    void truncatesAndOmitsBodiesPerOptions(@TempDir Path dir) throws Exception {
        HarExportOptions opts = new HarExportOptions(true, false, true, 4, false, false);
        Path target = dir.resolve("t.har");
        new HarFileExporter(new HarEntryWriter(new HarBodyCodec(null), opts), false)
                .export(target, List.of(HarFileExporterTest::sampleEntry), i -> { }, () -> false);

        JsonNode e = JSON.readTree(target.toFile()).at("/log/entries/0");
        assertEquals("<a h", e.at("/response/content/text").asText());
        assertTrue(e.at("/response/content/comment").asText().contains("truncated"));
        assertEquals("", e.at("/request/postData/text").asText());
    }

    @Test
    void cancelledExportLeavesNoFile(@TempDir Path dir) throws Exception {
        Path target = dir.resolve("c.har");
        HarFileExporter.Result r = new HarFileExporter(
                new HarEntryWriter(new HarBodyCodec(null), HarExportOptions.defaults()), false)
                .export(target, List.of(HarFileExporterTest::sampleEntry), i -> { }, () -> true);
        assertTrue(r.cancelled());
        try (var files = Files.list(dir)) {
            assertEquals(0, files.count());
        }
    }

    @Test
    void binaryRequestBodyUsesCustomEncodingField(@TempDir Path dir) throws Exception {
        HarModel.Request req = new HarModel.Request("POST", "https://x.test/up", "HTTP/1.1",
                List.of(new HarModel.Header("Content-Type", "application/octet-stream"), new HarModel.Header(null, null)),
                new byte[]{0, (byte) 0xff, 1}, 10);
        HarModel.Entry entry = new HarModel.Entry(req, null, null, -1, -1, null, null, null, "Repeater", -1);
        Path target = dir.resolve("b.har");
        new HarFileExporter(new HarEntryWriter(new HarBodyCodec(null), HarExportOptions.defaults()), false)
                .export(target, List.of(() -> entry), i -> { }, () -> false);

        JsonNode post = JSON.readTree(target.toFile()).at("/log/entries/0/request/postData");
        assertEquals("base64", post.get("_encoding").asText());
        assertFalse(post.has("encoding"));
        assertEquals("AP8B", post.get("text").asText());
    }

    @Test
    void startedDateTimeFallsBackToResponseDateHeader() {
        HarModel.Response resp = new HarModel.Response(200, "OK", "HTTP/2",
                List.of(new HarModel.Header("date", "Tue, 01 Dec 2026 03:59:58 GMT")), new byte[0], 0);
        HarModel.Entry e = new HarModel.Entry(new HarModel.Request("GET", "https://x.test/", "HTTP/2",
                List.of(), new byte[0], 0), resp, null, -1, -1, null, null, null, "Organizer", 1);
        assertEquals(ZonedDateTime.parse("2026-12-01T03:59:58Z").toInstant(),
                HarEntryWriter.startedAt(e).toInstant());
    }
}
