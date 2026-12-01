package com.easyhar.har;

import org.junit.jupiter.api.Test;

import java.io.StringWriter;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JsonStreamWriterTest {

    @Test
    void writesCompactNestedStructures() throws Exception {
        StringWriter sw = new StringWriter();
        JsonStreamWriter w = new JsonStreamWriter(sw, false);
        w.beginObject()
                .field("s", "a\"b\\c\n\u0001")
                .field("n", 42)
                .field("b", true)
                .name("arr").beginArray().value(1).value("x").beginObject().endObject().endArray()
                .name("empty").beginArray().endArray()
                .name("nil").value((String) null)
                .endObject();
        assertEquals("{\"s\":\"a\\\"b\\\\c\\n\\u0001\",\"n\":42,\"b\":true,"
                + "\"arr\":[1,\"x\",{}],\"empty\":[],\"nil\":null}", sw.toString());
    }

    @Test
    void prettyPrintIndents() throws Exception {
        StringWriter sw = new StringWriter();
        new JsonStreamWriter(sw, true).beginObject().field("a", 1)
                .name("b").beginArray().value(2).endArray().endObject();
        assertEquals("{\n  \"a\": 1,\n  \"b\": [\n    2\n  ]\n}", sw.toString());
    }

    @Test
    void escapesLineSeparators() throws Exception {
        StringWriter sw = new StringWriter();
        new JsonStreamWriter(sw, false).value("  ");
        assertEquals("\"\\u2028\\u2029\"", sw.toString());
    }
}
