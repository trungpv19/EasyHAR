package com.easyhar.ui;

import burp.api.montoya.MontoyaApi;
import burp.api.montoya.core.ByteArray;
import burp.api.montoya.utilities.CompressionType;
import com.easyhar.burp.MontoyaHarMapper;
import com.easyhar.har.HarBodyCodec;
import com.easyhar.har.HarEntryWriter;
import com.easyhar.har.HarExportOptions;
import com.easyhar.har.HarFileExporter;
import com.easyhar.har.HarModel;

import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.SwingWorker;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.Component;
import java.io.File;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/** Shared "pick a file, export in background, report back" flow for the tab and the context menu. */
public final class HarExportRunner {

    /** Callbacks are always invoked on the Swing EDT. */
    public interface Listener {
        void onProgress(int done, int total);

        void onFinished(String message, boolean error);
    }

    private static final String PREF_LAST_DIR = "easyhar.lastDir";
    private static final DateTimeFormatter FILE_TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    /** Handle to a running export. */
    public interface Handle {
        /** Requests cancellation; {@link Listener#onFinished} fires once the worker has stopped. */
        void cancel();
    }

    private final MontoyaApi api;
    private final Set<AtomicBoolean> running = ConcurrentHashMap.newKeySet();

    public HarExportRunner(MontoyaApi api) {
        this.api = api;
    }

    /**
     * Asks for a destination then exports in a background worker.
     *
     * @return a cancel handle, or null if the user aborted the file dialog
     */
    public Handle run(Component parent, String baseName,
                                 Supplier<List<Supplier<HarModel.Entry>>> collector,
                                 HarExportOptions options, Listener listener) {
        File file = chooseFile(parent, baseName);
        if (file == null) {
            return null;
        }
        // Own flag instead of SwingWorker.cancel(): done() must only run after the thread really stops.
        AtomicBoolean cancelled = new AtomicBoolean();
        running.add(cancelled);
        SwingWorker<HarFileExporter.Result, Integer> worker = new SwingWorker<>() {
            private int total;

            @Override
            protected HarFileExporter.Result doInBackground() throws Exception {
                MontoyaHarMapper.resetIpCache();
                List<Supplier<HarModel.Entry>> entries = collector.get();
                total = entries.size();
                publish(0);
                HarEntryWriter entryWriter = new HarEntryWriter(new HarBodyCodec(this::brotli), options);
                return new HarFileExporter(entryWriter, options.prettyPrint())
                        .export(file.toPath(), entries, this::publish, cancelled::get);
            }

            private byte[] brotli(byte[] data) {
                return api.utilities().compressionUtils()
                        .decompress(ByteArray.byteArray(data), CompressionType.BROTLI).getBytes();
            }

            @Override
            protected void process(List<Integer> chunks) {
                listener.onProgress(chunks.get(chunks.size() - 1), total);
            }

            @Override
            protected void done() {
                running.remove(cancelled);
                try {
                    HarFileExporter.Result r = get();
                    String msg = r.cancelled()
                            ? "Export cancelled."
                            : String.format("Exported %d entries to %s%s", r.written(), file.getAbsolutePath(),
                            r.failed() > 0 ? " (" + r.failed() + " skipped due to errors)" : "");
                    api.logging().logToOutput("[EasyHar] " + msg);
                    listener.onFinished(msg, false);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    listener.onFinished("Export interrupted.", true);
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause() != null ? e.getCause() : e;
                    api.logging().logToError("[EasyHar] Export failed", cause);
                    listener.onFinished("Export failed: " + cause.getMessage(), true);
                }
            }
        };
        worker.execute();
        return () -> cancelled.set(true);
    }

    /** Cancels every running export (extension unload). */
    public void cancelAll() {
        running.forEach(flag -> flag.set(true));
    }

    private File chooseFile(Component parent, String baseName) {
        JFileChooser chooser = new JFileChooser(lastDir());
        chooser.setDialogTitle("Export HAR");
        chooser.setFileFilter(new FileNameExtensionFilter("HTTP Archive (*.har)", "har"));
        chooser.setSelectedFile(new File(baseName + "-" + LocalDateTime.now().format(FILE_TS) + ".har"));
        while (chooser.showSaveDialog(parent) == JFileChooser.APPROVE_OPTION) {
            File file = chooser.getSelectedFile();
            if (!file.getName().toLowerCase(Locale.ROOT).endsWith(".har")) {
                file = new File(file.getParentFile(), file.getName() + ".har");
            }
            if (file.exists() && JOptionPane.showConfirmDialog(parent, file.getName() + " already exists. Overwrite?",
                    "Export HAR", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
                continue;
            }
            saveLastDir(file.getParentFile());
            return file;
        }
        return null;
    }

    private File lastDir() {
        try {
            String dir = api.persistence().preferences().getString(PREF_LAST_DIR);
            return dir == null ? null : new File(dir);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private void saveLastDir(File dir) {
        try {
            if (dir != null) {
                api.persistence().preferences().setString(PREF_LAST_DIR, dir.getAbsolutePath());
            }
        } catch (RuntimeException ignored) {
            // Preferences are a convenience only.
        }
    }
}
