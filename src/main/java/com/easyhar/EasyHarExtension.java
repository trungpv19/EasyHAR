package com.easyhar;

import burp.api.montoya.BurpExtension;
import burp.api.montoya.MontoyaApi;
import com.easyhar.burp.TrafficCollector;
import com.easyhar.har.HarFileExporter;
import com.easyhar.ui.EasyHarTab;
import com.easyhar.ui.HarContextMenuProvider;
import com.easyhar.ui.HarExportRunner;

import javax.swing.SwingUtilities;
import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/** Burp Suite entry point: registers the EasyHar tab and the "Export to HAR" context menu. */
public final class EasyHarExtension implements BurpExtension {

    @Override
    public void initialize(MontoyaApi api) {
        api.extension().setName(HarFileExporter.CREATOR_NAME);

        TrafficCollector collector = new TrafficCollector(api);
        HarExportRunner runner = new HarExportRunner(api);
        EasyHarTab tab = onEdt(() -> {
            EasyHarTab t = new EasyHarTab(collector, runner);
            api.userInterface().applyThemeToComponent(t);
            return t;
        });

        api.userInterface().registerSuiteTab(HarFileExporter.CREATOR_NAME, tab);
        api.userInterface().registerContextMenuItemsProvider(new HarContextMenuProvider(api, collector, runner, tab));

        api.extension().registerUnloadingHandler(runner::cancelAll);

        api.logging().logToOutput("EasyHar " + HarFileExporter.CREATOR_VERSION
                + " loaded - use the EasyHar tab or right-click > Extensions > EasyHar > Export to HAR.");
    }

    /** Swing components must be created on the EDT; initialize() runs on a Burp worker thread. */
    private static <T> T onEdt(Supplier<T> factory) {
        if (SwingUtilities.isEventDispatchThread()) {
            return factory.get();
        }
        AtomicReference<T> ref = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> ref.set(factory.get()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while building EasyHar UI", e);
        } catch (InvocationTargetException e) {
            throw new IllegalStateException("Failed to build EasyHar UI", e.getCause());
        }
        return ref.get();
    }
}
