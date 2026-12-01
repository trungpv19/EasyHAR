package com.easyhar.har;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HarHttpParsingTest {

    @Test
    void parsesQueryStringIgnoringFragment() {
        List<HarHttpParsing.NameValue> q = HarHttpParsing.queryString("https://x.test/p?a=1&b=hello%20world&flag&c=%ZZ#frag=1");
        assertEquals(4, q.size());
        assertEquals(new HarHttpParsing.NameValue("a", "1"), q.get(0));
        assertEquals(new HarHttpParsing.NameValue("b", "hello world"), q.get(1));
        assertEquals(new HarHttpParsing.NameValue("flag", ""), q.get(2));
        assertEquals(new HarHttpParsing.NameValue("c", "%ZZ"), q.get(3));
        assertTrue(HarHttpParsing.queryString("https://x.test/").isEmpty());
    }

    @Test
    void parsesRequestCookies() {
        List<HarHttpParsing.Cookie> c = HarHttpParsing.requestCookies(List.of(
                new HarModel.Header("Cookie", "sid=abc; theme=dark"),
                new HarModel.Header("cookie", "x=1=2")));
        assertEquals(3, c.size());
        assertEquals("sid", c.get(0).name());
        assertEquals("dark", c.get(1).value());
        assertEquals("1=2", c.get(2).value());
        assertNull(c.get(0).httpOnly());
    }

    @Test
    void parsesSetCookieAttributes() {
        HarHttpParsing.Cookie c = HarHttpParsing.parseSetCookie(
                "sid=abc; Path=/; Domain=.x.test; Expires=Wed, 21 Oct 2026 07:28:00 GMT; HttpOnly; Secure; SameSite=Lax");
        assertEquals("sid", c.name());
        assertEquals("abc", c.value());
        assertEquals("/", c.path());
        assertEquals(".x.test", c.domain());
        assertEquals("2026-10-21T07:28:00Z", c.expires());
        assertTrue(c.httpOnly());
        assertTrue(c.secure());
        assertEquals("Lax", c.sameSite());
        assertNull(HarHttpParsing.parseSetCookie("=novalue"));
    }

    @Test
    void parsesLegacyDashedExpiresAndDropsGarbage() {
        assertEquals("1970-01-01T00:00:00Z",
                HarHttpParsing.parseSetCookie("x=; expires=Thu, 01-Jan-1970 00:00:00 GMT").expires());
        assertNull(HarHttpParsing.parseSetCookie("x=1; expires=not-a-date").expires());
    }
}
