package com.easyhar.burp;

import burp.api.montoya.core.Annotations;
import burp.api.montoya.core.HighlightColor;
import burp.api.montoya.http.HttpService;
import burp.api.montoya.http.handler.TimingData;
import burp.api.montoya.http.message.HttpHeader;
import burp.api.montoya.http.message.HttpRequestResponse;
import burp.api.montoya.http.message.requests.HttpRequest;
import burp.api.montoya.http.message.responses.HttpResponse;
import burp.api.montoya.proxy.ProxyHttpRequestResponse;
import com.easyhar.har.HarModel;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Converts Montoya request/response objects into the plain {@link HarModel}. */
public final class MontoyaHarMapper {

    private static final Map<String, String> IP_CACHE = new ConcurrentHashMap<>();

    private MontoyaHarMapper() {
    }

    public static HarModel.Entry fromProxy(ProxyHttpRequestResponse item, boolean resolveIp) {
        TimingData timing = safeTiming(item);
        ZonedDateTime started = timing != null && timing.timeRequestSent() != null
                ? timing.timeRequestSent() : item.time();
        return build(item.request(), item.hasResponse() ? item.response() : null,
                resolveIp ? item.httpService() : null, item.annotations(), timing, started, "Proxy", item.id());
    }

    public static HarModel.Entry fromRequestResponse(HttpRequestResponse item, String source, int burpId,
                                                     boolean resolveIp) {
        TimingData timing = item.timingData().orElse(null);
        ZonedDateTime started = timing != null ? timing.timeRequestSent() : null;
        return build(item.request(), item.hasResponse() ? item.response() : null,
                resolveIp ? item.httpService() : null, item.annotations(), timing, started, source, burpId);
    }

    /** @param service null skips the IP lookup (serverIPAddress is then omitted) */
    private static HarModel.Entry build(HttpRequest req, HttpResponse resp, HttpService service,
                                        Annotations annotations, TimingData timing, ZonedDateTime started,
                                        String source, int burpId) {
        long wait = -1;
        long receive = -1;
        if (timing != null) {
            Duration first = timing.timeBetweenRequestSentAndStartOfResponse();
            Duration end = timing.timeBetweenRequestSentAndEndOfResponse();
            if (first != null) {
                wait = first.toMillis();
            }
            if (first != null && end != null) {
                receive = Math.max(0, end.minus(first).toMillis());
            }
        }
        String notes = null;
        String highlight = null;
        if (annotations != null) {
            notes = annotations.hasNotes() ? annotations.notes() : null;
            HighlightColor color = annotations.hasHighlightColor() ? annotations.highlightColor() : null;
            highlight = color == null || color == HighlightColor.NONE ? null : color.displayName();
        }
        return new HarModel.Entry(toRequest(req), resp == null ? null : toResponse(resp), started,
                wait, receive, serverIp(service), notes, highlight, source, burpId);
    }

    private static HarModel.Request toRequest(HttpRequest r) {
        return new HarModel.Request(r.method(), r.url(), r.httpVersion(), headers(r.headers()),
                r.body().getBytes(), r.bodyOffset());
    }

    private static HarModel.Response toResponse(HttpResponse r) {
        return new HarModel.Response(r.statusCode(), r.reasonPhrase(), r.httpVersion(), headers(r.headers()),
                r.body().getBytes(), r.bodyOffset());
    }

    private static List<HarModel.Header> headers(List<HttpHeader> headers) {
        List<HarModel.Header> out = new ArrayList<>(headers.size());
        for (HttpHeader h : headers) {
            out.add(new HarModel.Header(h.name(), h.value()));
        }
        return out;
    }

    private static TimingData safeTiming(ProxyHttpRequestResponse item) {
        try {
            return item.timingData();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String serverIp(HttpService service) {
        if (service == null) {
            return null;
        }
        // ipAddress() may resolve DNS: cache per host so big exports don't stall.
        String ip = IP_CACHE.computeIfAbsent(service.host(), host -> {
            try {
                String resolved = service.ipAddress();
                return resolved == null ? "" : resolved;
            } catch (RuntimeException e) {
                return "";
            }
        });
        return ip.isEmpty() ? null : ip;
    }

    /** Clears cached host -> IP lookups (call before each export). */
    public static void resetIpCache() {
        IP_CACHE.clear();
    }
}
