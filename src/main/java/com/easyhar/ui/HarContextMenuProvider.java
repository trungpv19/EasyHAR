package com.easyhar.ui;

import burp.api.montoya.MontoyaApi;
import burp.api.montoya.http.message.HttpRequestResponse;
import burp.api.montoya.ui.contextmenu.ContextMenuEvent;
import burp.api.montoya.ui.contextmenu.ContextMenuItemsProvider;
import burp.api.montoya.ui.contextmenu.MessageEditorHttpRequestResponse;
import com.easyhar.burp.TrafficCollector;
import com.easyhar.har.HarExportOptions;

import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import java.awt.Component;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Right-click "Export to HAR" for any Burp tool: Proxy, Target, Logger,
 * Repeater, Intruder results, Organizer, Scanner...
 */
public final class HarContextMenuProvider implements ContextMenuItemsProvider {

    private final MontoyaApi api;
    private final TrafficCollector collector;
    private final HarExportRunner runner;
    private final EasyHarTab tab;

    public HarContextMenuProvider(MontoyaApi api, TrafficCollector collector, HarExportRunner runner, EasyHarTab tab) {
        this.api = api;
        this.collector = collector;
        this.runner = runner;
        this.tab = tab;
    }

    @Override
    public List<Component> provideMenuItems(ContextMenuEvent event) {
        List<HttpRequestResponse> items = new ArrayList<>(event.selectedRequestResponses());
        if (items.isEmpty()) {
            // Message editors (Repeater, Intruder payload view, ...) expose a single item.
            event.messageEditorRequestResponse()
                    .map(MessageEditorHttpRequestResponse::requestResponse)
                    .ifPresent(items::add);
        }
        if (items.isEmpty()) {
            return List.of();
        }
        String tool = event.toolType() == null ? "Burp" : event.toolType().toolName();
        String label = items.size() == 1 ? "Export to HAR (1 item)" : "Export to HAR (" + items.size() + " items)";
        JMenuItem menuItem = new JMenuItem(label);
        menuItem.addActionListener(e -> export(items, tool));
        return List.of(menuItem);
    }

    private void export(List<HttpRequestResponse> items, String tool) {
        Component parent = api.userInterface().swingUtils().suiteFrame();
        String baseName = "burp-" + tool.toLowerCase(Locale.ROOT).replace(' ', '-');
        HarExportOptions options = tab.currentOptions();
        runner.run(parent, baseName, () -> collector.fromSelection(items, tool, options.resolveServerIp()), options,
                new HarExportRunner.Listener() {
                    @Override
                    public void onProgress(int done, int total) {
                        // Selections are small; only the final result is shown.
                    }

                    @Override
                    public void onFinished(String message, boolean error) {
                        JOptionPane.showMessageDialog(parent, message, "EasyHar",
                                error ? JOptionPane.ERROR_MESSAGE : JOptionPane.INFORMATION_MESSAGE);
                    }
                });
    }
}
