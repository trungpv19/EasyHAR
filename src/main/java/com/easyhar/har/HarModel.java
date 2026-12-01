package com.easyhar.har;

import java.time.ZonedDateTime;
import java.util.List;

/**
 * Plain, Burp-independent data model consumed by {@link HarEntryWriter}.
 * Keeping it free of Montoya types makes the HAR logic unit-testable.
 */
public final class HarModel {

    private HarModel() {
    }

    // Compact constructors normalise nulls so a malformed Burp item can never
    // throw half-way through writing an entry (which would corrupt the JSON).

    public record Header(String name, String value) {
        public Header {
            name = name == null ? "" : name;
            value = value == null ? "" : value;
        }
    }

    public record Request(String method, String url, String httpVersion,
                          List<Header> headers, byte[] body, int headersSize) {
        public Request {
            method = method == null ? "" : method;
            url = url == null ? "" : url;
            httpVersion = httpVersion == null ? "" : httpVersion;
            headers = headers == null ? List.of() : headers;
            body = body == null ? new byte[0] : body;
        }
    }

    public record Response(int status, String statusText, String httpVersion,
                           List<Header> headers, byte[] body, int headersSize) {
        public Response {
            statusText = statusText == null ? "" : statusText;
            httpVersion = httpVersion == null ? "" : httpVersion;
            headers = headers == null ? List.of() : headers;
            body = body == null ? new byte[0] : body;
        }
    }

    /**
     * One captured exchange.
     *
     * @param response  may be null when Burp holds no response (timeout, dropped, ...)
     * @param waitMs    time to first response byte, -1 if unknown
     * @param receiveMs time to read the response, -1 if unknown
     * @param source    Burp tool the item came from (Proxy, Target, Repeater, ...)
     * @param burpId    Burp item id (proxy history #), -1 if none
     */
    public record Entry(Request request, Response response, ZonedDateTime startedAt,
                        long waitMs, long receiveMs, String serverIp, String comment,
                        String highlight, String source, int burpId) {
    }

    /** Finds the first header value (case-insensitive) or null. */
    public static String headerValue(List<Header> headers, String name) {
        for (Header h : headers) {
            if (h.name().equalsIgnoreCase(name)) {
                return h.value();
            }
        }
        return null;
    }
}
