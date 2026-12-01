package com.easyhar.har;

import java.io.IOException;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/** Serialises a {@link HarModel.Entry} as a HAR 1.2 "entries[]" object. */
public final class HarEntryWriter {

    static final DateTimeFormatter HAR_DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX");

    private final HarBodyCodec codec;
    private final HarExportOptions options;

    public HarEntryWriter(HarBodyCodec codec, HarExportOptions options) {
        this.codec = codec;
        this.options = options;
    }

    public void write(JsonStreamWriter w, HarModel.Entry e) throws IOException {
        long wait = Math.max(0, e.waitMs());
        long receive = Math.max(0, e.receiveMs());
        ZonedDateTime started = startedAt(e);

        w.beginObject();
        w.field("startedDateTime", started.format(HAR_DATE));
        w.field("time", wait + receive);
        writeRequest(w, e.request());
        writeResponse(w, e.response());
        w.name("cache").beginObject().endObject();
        writeTimings(w, wait, receive);
        if (notBlank(e.serverIp())) {
            w.field("serverIPAddress", e.serverIp());
        }
        if (notBlank(e.comment())) {
            w.field("comment", e.comment());
        }
        if (notBlank(e.source())) {
            w.field("_source", e.source());
        }
        if (e.burpId() >= 0) {
            w.field("_burpId", e.burpId());
        }
        if (notBlank(e.highlight())) {
            w.field("_highlight", e.highlight());
        }
        w.endObject();
    }

    /**
     * Burp timing data when available; otherwise the response Date header (items in
     * Organizer / site map have no timing); export time as the last resort.
     */
    static ZonedDateTime startedAt(HarModel.Entry e) {
        if (e.startedAt() != null) {
            return e.startedAt();
        }
        if (e.response() != null) {
            ZonedDateTime date = HarHttpParsing.parseHttpDate(HarModel.headerValue(e.response().headers(), "Date"));
            if (date != null) {
                return date.withZoneSameInstant(ZoneId.systemDefault());
            }
        }
        return ZonedDateTime.now();
    }

    private void writeRequest(JsonStreamWriter w, HarModel.Request r) throws IOException {
        w.name("request").beginObject();
        w.field("method", r.method());
        w.field("url", r.url());
        w.field("httpVersion", r.httpVersion());
        writeCookies(w, HarHttpParsing.requestCookies(r.headers()));
        writeHeaders(w, r.headers());
        writeNameValues(w, "queryString", HarHttpParsing.queryString(r.url()));
        if (r.body().length > 0) {
            writePostData(w, r);
        }
        w.field("headersSize", r.headersSize());
        w.field("bodySize", r.body().length);
        w.endObject();
    }

    private void writePostData(JsonStreamWriter w, HarModel.Request r) throws IOException {
        String mime = orEmpty(HarModel.headerValue(r.headers(), "Content-Type"));
        w.name("postData").beginObject();
        w.field("mimeType", mime);
        if (!options.includeRequestBodies()) {
            w.field("text", "");
            w.field("comment", "Request body omitted by EasyHar");
        } else {
            HarBodyCodec.Decoded body = decode(r.body(), r.headers());
            HarBodyCodec.Rendered rendered = HarBodyCodec.render(body.data(), mime);
            w.field("text", rendered.text());
            if (rendered.base64()) {
                // HAR 1.2 has no postData.encoding: use a custom field so consumers are not misled.
                w.field("_encoding", "base64");
                w.field("comment", "Binary request body: text is base64-encoded"
                        + (body.truncated() ? "; " + truncatedNote(body.size()) : ""));
            } else {
                if (mime.toLowerCase(Locale.ROOT).contains("x-www-form-urlencoded")) {
                    writeNameValues(w, "params", HarHttpParsing.formPairs(rendered.text()));
                }
                if (body.truncated()) {
                    w.field("comment", truncatedNote(body.size()));
                }
            }
        }
        w.endObject();
    }

    private void writeResponse(JsonStreamWriter w, HarModel.Response r) throws IOException {
        w.name("response").beginObject();
        if (r == null) {
            w.field("status", 0).field("statusText", "").field("httpVersion", "");
            w.name("cookies").beginArray().endArray();
            w.name("headers").beginArray().endArray();
            w.name("content").beginObject().field("size", 0).field("mimeType", "x-unknown").endObject();
            w.field("redirectURL", "").field("headersSize", -1).field("bodySize", -1);
            w.field("_error", "No response recorded by Burp");
            w.endObject();
            return;
        }
        w.field("status", r.status());
        w.field("statusText", orEmpty(r.statusText()));
        w.field("httpVersion", r.httpVersion());
        writeCookies(w, HarHttpParsing.responseCookies(r.headers()));
        writeHeaders(w, r.headers());
        writeContent(w, r);
        w.field("redirectURL", orEmpty(HarModel.headerValue(r.headers(), "Location")));
        w.field("headersSize", r.headersSize());
        w.field("bodySize", r.body().length);
        w.endObject();
    }

    private void writeContent(JsonStreamWriter w, HarModel.Response r) throws IOException {
        String mime = orEmpty(HarModel.headerValue(r.headers(), "Content-Type"));
        w.name("content").beginObject();
        if (!options.includeResponseBodies()) {
            w.field("size", r.body().length).field("mimeType", mime);
            w.field("comment", "Response body omitted by EasyHar");
            w.endObject();
            return;
        }
        HarBodyCodec.Decoded body = decode(r.body(), r.headers());
        w.field("size", body.size());
        if (body.size() < r.body().length) {
            w.field("compression", r.body().length - body.size());
        }
        w.field("mimeType", mime);
        HarBodyCodec.Rendered rendered = HarBodyCodec.render(body.data(), mime);
        w.field("text", rendered.text());
        if (rendered.base64()) {
            w.field("encoding", "base64");
        }
        if (body.truncated()) {
            w.field("comment", truncatedNote(body.size()));
        }
        w.endObject();
    }

    private static void writeTimings(JsonStreamWriter w, long wait, long receive) throws IOException {
        w.name("timings").beginObject();
        w.field("blocked", -1).field("dns", -1).field("connect", -1).field("ssl", -1);
        w.field("send", 0).field("wait", wait).field("receive", receive);
        w.endObject();
    }

    private static void writeHeaders(JsonStreamWriter w, List<HarModel.Header> headers) throws IOException {
        w.name("headers").beginArray();
        for (HarModel.Header h : headers) {
            w.beginObject().field("name", h.name()).field("value", h.value()).endObject();
        }
        w.endArray();
    }

    private static void writeNameValues(JsonStreamWriter w, String field, List<HarHttpParsing.NameValue> pairs)
            throws IOException {
        w.name(field).beginArray();
        for (HarHttpParsing.NameValue p : pairs) {
            w.beginObject().field("name", p.name()).field("value", p.value()).endObject();
        }
        w.endArray();
    }

    private static void writeCookies(JsonStreamWriter w, List<HarHttpParsing.Cookie> cookies) throws IOException {
        w.name("cookies").beginArray();
        for (HarHttpParsing.Cookie c : cookies) {
            w.beginObject().field("name", c.name()).field("value", c.value());
            if (c.path() != null) w.field("path", c.path());
            if (c.domain() != null) w.field("domain", c.domain());
            if (c.expires() != null) w.field("expires", c.expires());
            if (c.httpOnly() != null) w.field("httpOnly", c.httpOnly());
            if (c.secure() != null) w.field("secure", c.secure());
            if (c.sameSite() != null) w.field("sameSite", c.sameSite());
            w.endObject();
        }
        w.endArray();
    }

    private HarBodyCodec.Decoded decode(byte[] body, List<HarModel.Header> headers) {
        return options.decodeBodies()
                ? codec.decode(body, headers, options.maxBodyBytes())
                : HarBodyCodec.raw(body, options.maxBodyBytes());
    }

    private String truncatedNote(long originalSize) {
        return "Body truncated by EasyHar to " + options.maxBodyBytes() + " of " + originalSize + " bytes";
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s;
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
