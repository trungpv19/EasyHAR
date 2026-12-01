package com.easyhar.har;

import java.io.IOException;
import java.io.Writer;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Minimal streaming JSON writer so huge histories can be exported without
 * building the whole document in memory and without third-party libraries.
 */
public final class JsonStreamWriter implements AutoCloseable {

    private final Writer out;
    private final boolean pretty;
    /** One entry per open container: true = no element written yet. */
    private final Deque<Boolean> firstInScope = new ArrayDeque<>();
    private boolean afterName;

    public JsonStreamWriter(Writer out, boolean pretty) {
        this.out = out;
        this.pretty = pretty;
    }

    public JsonStreamWriter beginObject() throws IOException {
        return open('{');
    }

    public JsonStreamWriter endObject() throws IOException {
        return close('}');
    }

    public JsonStreamWriter beginArray() throws IOException {
        return open('[');
    }

    public JsonStreamWriter endArray() throws IOException {
        return close(']');
    }

    public JsonStreamWriter name(String name) throws IOException {
        separator();
        writeString(name);
        out.write(pretty ? ": " : ":");
        afterName = true;
        return this;
    }

    public JsonStreamWriter value(String value) throws IOException {
        separator();
        if (value == null) {
            out.write("null");
        } else {
            writeString(value);
        }
        return this;
    }

    public JsonStreamWriter value(long value) throws IOException {
        separator();
        out.write(Long.toString(value));
        return this;
    }

    public JsonStreamWriter value(double value) throws IOException {
        separator();
        out.write(Double.isFinite(value) ? Double.toString(value) : "0");
        return this;
    }

    public JsonStreamWriter value(boolean value) throws IOException {
        separator();
        out.write(value ? "true" : "false");
        return this;
    }

    /** Convenience: name + string value. */
    public JsonStreamWriter field(String name, String value) throws IOException {
        return name(name).value(value);
    }

    public JsonStreamWriter field(String name, long value) throws IOException {
        return name(name).value(value);
    }

    public JsonStreamWriter field(String name, double value) throws IOException {
        return name(name).value(value);
    }

    public JsonStreamWriter field(String name, boolean value) throws IOException {
        return name(name).value(value);
    }

    public void flush() throws IOException {
        out.flush();
    }

    @Override
    public void close() throws IOException {
        out.close();
    }

    private JsonStreamWriter open(char c) throws IOException {
        separator();
        out.write(c);
        firstInScope.push(Boolean.TRUE);
        return this;
    }

    private JsonStreamWriter close(char c) throws IOException {
        boolean empty = firstInScope.pop();
        if (!empty) {
            newline();
        }
        out.write(c);
        return this;
    }

    /** Writes the comma/newline/indent required before the next token. */
    private void separator() throws IOException {
        if (afterName) {
            afterName = false;
            return;
        }
        if (firstInScope.isEmpty()) {
            return;
        }
        if (!firstInScope.peek()) {
            out.write(',');
        } else {
            firstInScope.pop();
            firstInScope.push(Boolean.FALSE);
        }
        newline();
    }

    private void newline() throws IOException {
        if (!pretty) {
            return;
        }
        out.write('\n');
        for (int i = 0; i < firstInScope.size(); i++) {
            out.write("  ");
        }
    }

    private void writeString(String s) throws IOException {
        out.write('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> out.write("\\\"");
                case '\\' -> out.write("\\\\");
                case '\n' -> out.write("\\n");
                case '\r' -> out.write("\\r");
                case '\t' -> out.write("\\t");
                case '\b' -> out.write("\\b");
                case '\f' -> out.write("\\f");
                default -> {
                    if (c < 0x20 || c == ' ' || c == ' ') {
                        out.write(String.format("\\u%04x", (int) c));
                    } else {
                        out.write(c);
                    }
                }
            }
        }
        out.write('"');
    }
}
