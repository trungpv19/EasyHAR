package com.easyhar.har;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Pure parsing helpers for the HAR fields derived from headers and URLs. */
public final class HarHttpParsing {

    /** HAR cookie; null fields are omitted from output. */
    public record Cookie(String name, String value, String path, String domain, String expires,
                         Boolean httpOnly, Boolean secure, String sameSite) {
    }

    public record NameValue(String name, String value) {
    }

    private HarHttpParsing() {
    }

    /** Parses the query string of a URL ("?a=1&b=2#frag") into decoded pairs. */
    public static List<NameValue> queryString(String url) {
        if (url == null) {
            return List.of();
        }
        int q = url.indexOf('?');
        if (q < 0) {
            return List.of();
        }
        int hash = url.indexOf('#', q);
        return formPairs(url.substring(q + 1, hash < 0 ? url.length() : hash));
    }

    /** Parses application/x-www-form-urlencoded content into decoded pairs. */
    public static List<NameValue> formPairs(String encoded) {
        List<NameValue> out = new ArrayList<>();
        if (encoded == null || encoded.isEmpty()) {
            return out;
        }
        for (String pair : encoded.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int eq = pair.indexOf('=');
            String name = eq < 0 ? pair : pair.substring(0, eq);
            String value = eq < 0 ? "" : pair.substring(eq + 1);
            out.add(new NameValue(urlDecode(name), urlDecode(value)));
        }
        return out;
    }

    /** Parses all Cookie request headers. */
    public static List<Cookie> requestCookies(List<HarModel.Header> headers) {
        List<Cookie> out = new ArrayList<>();
        for (HarModel.Header h : headers) {
            if (!h.name().equalsIgnoreCase("Cookie")) {
                continue;
            }
            for (String part : h.value().split(";")) {
                String p = part.trim();
                if (p.isEmpty()) {
                    continue;
                }
                int eq = p.indexOf('=');
                String name = eq < 0 ? p : p.substring(0, eq).trim();
                String value = eq < 0 ? "" : p.substring(eq + 1).trim();
                out.add(new Cookie(name, value, null, null, null, null, null, null));
            }
        }
        return out;
    }

    /** Parses all Set-Cookie response headers, including attributes. */
    public static List<Cookie> responseCookies(List<HarModel.Header> headers) {
        List<Cookie> out = new ArrayList<>();
        for (HarModel.Header h : headers) {
            if (h.name().equalsIgnoreCase("Set-Cookie")) {
                Cookie c = parseSetCookie(h.value());
                if (c != null) {
                    out.add(c);
                }
            }
        }
        return out;
    }

    static Cookie parseSetCookie(String header) {
        String[] parts = header.split(";");
        String first = parts[0].trim();
        int eq = first.indexOf('=');
        if (first.isEmpty() || eq == 0) {
            return null;
        }
        String name = eq < 0 ? first : first.substring(0, eq).trim();
        String value = eq < 0 ? "" : first.substring(eq + 1).trim();
        String path = null;
        String domain = null;
        String expires = null;
        String sameSite = null;
        boolean httpOnly = false;
        boolean secure = false;
        for (int i = 1; i < parts.length; i++) {
            String attr = parts[i].trim();
            int aeq = attr.indexOf('=');
            String key = (aeq < 0 ? attr : attr.substring(0, aeq)).trim().toLowerCase(Locale.ROOT);
            String val = aeq < 0 ? "" : attr.substring(aeq + 1).trim();
            switch (key) {
                case "path" -> path = val;
                case "domain" -> domain = val;
                case "expires" -> expires = toIsoDate(val);
                case "samesite" -> sameSite = val;
                case "httponly" -> httpOnly = true;
                case "secure" -> secure = true;
                default -> {
                    // max-age, priority, partitioned... are not part of HAR 1.2
                }
            }
        }
        return new Cookie(name, value, path, domain, expires, httpOnly, secure, sameSite);
    }

    private static final List<DateTimeFormatter> HTTP_DATES = List.of(
            DateTimeFormatter.RFC_1123_DATE_TIME,
            DateTimeFormatter.ofPattern("EEE, dd-MMM-yyyy HH:mm:ss zzz", Locale.US),
            DateTimeFormatter.ofPattern("EEE, dd-MMM-yy HH:mm:ss zzz", Locale.US),
            DateTimeFormatter.ofPattern("EEE MMM d HH:mm:ss yyyy", Locale.US).withZone(java.time.ZoneOffset.UTC));

    /** Parses an HTTP date (RFC 1123, legacy dashed form, asctime); null when unparsable. */
    public static ZonedDateTime parseHttpDate(String date) {
        if (date == null) {
            return null;
        }
        String d = date.replace("\"", "").trim();
        for (DateTimeFormatter f : HTTP_DATES) {
            try {
                return ZonedDateTime.parse(d, f);
            } catch (Exception ignored) {
                // try the next format
            }
        }
        return null;
    }

    /** Cookie Expires -> ISO 8601; null when unparsable because HAR requires a valid date-time. */
    static String toIsoDate(String date) {
        ZonedDateTime parsed = parseHttpDate(date);
        return parsed == null ? null : parsed.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    static String urlDecode(String s) {
        try {
            return URLDecoder.decode(s, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return s;
        }
    }
}
