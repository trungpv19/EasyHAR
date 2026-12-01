package com.easyhar.har;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * Writes a complete HAR 1.2 document. Entries are materialised lazily one at a
 * time so memory stays flat even for very large Burp projects.
 */
public final class HarFileExporter {

    public static final String CREATOR_NAME = "EasyHar";
    public static final String CREATOR_VERSION = "1.1.0";

    /** Outcome of an export run. */
    public record Result(int written, int failed, boolean cancelled) {
    }

    private final HarEntryWriter entryWriter;
    private final boolean pretty;

    public HarFileExporter(HarEntryWriter entryWriter, boolean pretty) {
        this.entryWriter = entryWriter;
        this.pretty = pretty;
    }

    /**
     * Exports to {@code target} via a temp file that is atomically moved into
     * place, so a failed or cancelled run never leaves a half-written HAR.
     */
    public Result export(Path target, List<Supplier<HarModel.Entry>> entries,
                         IntConsumer progress, BooleanSupplier cancelled) throws IOException {
        Path dir = target.toAbsolutePath().getParent();
        Path tmp = Files.createTempFile(dir, ".easyhar-", ".tmp");
        try {
            Result result;
            try (Writer out = new BufferedWriter(new OutputStreamWriter(
                    Files.newOutputStream(tmp), StandardCharsets.UTF_8), 1 << 16)) {
                result = write(out, entries, progress, cancelled);
            }
            if (result.cancelled() || cancelled.getAsBoolean()) {
                return new HarFileExporter.Result(result.written(), result.failed(), true);
            }
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return result;
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** Streams the HAR document to {@code out}; failing entries are skipped and counted. */
    public Result write(Writer out, List<Supplier<HarModel.Entry>> entries,
                        IntConsumer progress, BooleanSupplier cancelled) throws IOException {
        JsonStreamWriter w = new JsonStreamWriter(out, pretty);
        w.beginObject().name("log").beginObject();
        w.field("version", "1.2");
        w.name("creator").beginObject()
                .field("name", CREATOR_NAME).field("version", CREATOR_VERSION).endObject();
        w.name("pages").beginArray().endArray();
        w.name("entries").beginArray();

        int written = 0;
        int failed = 0;
        for (int i = 0; i < entries.size(); i++) {
            if (cancelled.getAsBoolean()) {
                return new Result(written, failed, true);
            }
            HarModel.Entry entry;
            try {
                entry = entries.get(i).get();
            } catch (RuntimeException e) {
                failed++;
                continue;
            }
            if (entry == null) {
                failed++;
                continue;
            }
            entryWriter.write(w, entry);
            written++;
            progress.accept(i + 1);
        }

        w.endArray().endObject().endObject();
        w.flush();
        return new Result(written, failed, false);
    }
}
