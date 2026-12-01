package com.easyhar.ui;

import com.easyhar.burp.TrafficCollector;
import com.easyhar.har.HarExportOptions;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/** The "EasyHar" suite tab: bulk export of Burp's stored traffic plus shared export options. */
public final class EasyHarTab extends JPanel {

    private final JCheckBox proxySource = new JCheckBox(TrafficCollector.Source.PROXY_HISTORY.label(), true);
    private final JCheckBox siteMapSource = new JCheckBox(TrafficCollector.Source.SITE_MAP.label());
    private final JCheckBox organizerSource = new JCheckBox(TrafficCollector.Source.ORGANIZER.label());

    private final JCheckBox inScopeOnly = new JCheckBox("In-scope items only");
    private final JCheckBox withResponseOnly = new JCheckBox("Only items with a response");
    private final JTextField urlRegex = new JTextField(32);

    private final JCheckBox requestBodies = new JCheckBox("Include request bodies", true);
    private final JCheckBox responseBodies = new JCheckBox("Include response bodies", true);
    private final JCheckBox decodeBodies = new JCheckBox("Decode chunked / gzip / deflate / br bodies", true);
    private final JSpinner maxBodyMb = new JSpinner(new SpinnerNumberModel(10, 0, 1024, 1));
    private final JCheckBox prettyPrint = new JCheckBox("Pretty-print JSON");
    private final JCheckBox resolveIp = new JCheckBox("Resolve server IP address (DNS lookup per host)");

    private final JButton exportButton = new JButton("Export HAR...");
    private final JButton cancelButton = new JButton("Cancel");
    private final JProgressBar progress = new JProgressBar();
    private final JLabel status = new JLabel("Ready.");

    private final TrafficCollector collector;
    private final HarExportRunner runner;
    private HarExportRunner.Handle worker;

    public EasyHarTab(TrafficCollector collector, HarExportRunner runner) {
        super(new BorderLayout());
        this.collector = collector;
        this.runner = runner;

        JPanel content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        content.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        content.add(section("Sources", proxySource, siteMapSource, organizerSource));
        content.add(section("Filters", inScopeOnly, withResponseOnly, row(new JLabel("URL regex:"), urlRegex)));
        content.add(section("Content", requestBodies, responseBodies, decodeBodies,
                row(new JLabel("Max body size (MB, 0 = unlimited):"), maxBodyMb), prettyPrint, resolveIp));
        content.add(section("Export", row(exportButton, cancelButton, progress), row(status)));
        // Plain text only: Burp disables HTML rendering in extension labels.
        content.add(section("Tip",
                new JLabel("Repeater, Logger, Intruder and Scanner items cannot be listed through the Burp API."),
                new JLabel("To export them: select the items, then right-click \u2192 Extensions \u2192 EasyHar \u2192 Export to HAR.")));
        content.add(Box.createVerticalGlue());
        add(content, BorderLayout.NORTH);

        cancelButton.setEnabled(false);
        progress.setStringPainted(true);
        exportButton.addActionListener(e -> startExport());
        cancelButton.addActionListener(e -> {
            if (worker != null) {
                worker.cancel();
                cancelButton.setEnabled(false);
                status.setText("Cancelling...");
            }
        });
    }

    /** Options shared with the context-menu export. */
    public HarExportOptions currentOptions() {
        long maxBytes = ((Number) maxBodyMb.getValue()).longValue() * 1024 * 1024;
        return new HarExportOptions(responseBodies.isSelected(), requestBodies.isSelected(),
                decodeBodies.isSelected(), maxBytes, prettyPrint.isSelected(), resolveIp.isSelected());
    }

    private void startExport() {
        Set<TrafficCollector.Source> sources = EnumSet.noneOf(TrafficCollector.Source.class);
        if (proxySource.isSelected()) sources.add(TrafficCollector.Source.PROXY_HISTORY);
        if (siteMapSource.isSelected()) sources.add(TrafficCollector.Source.SITE_MAP);
        if (organizerSource.isSelected()) sources.add(TrafficCollector.Source.ORGANIZER);
        if (sources.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Select at least one source.", "EasyHar", JOptionPane.WARNING_MESSAGE);
            return;
        }
        Pattern pattern;
        try {
            String re = urlRegex.getText().trim();
            pattern = re.isEmpty() ? null : Pattern.compile(re, Pattern.CASE_INSENSITIVE);
        } catch (PatternSyntaxException ex) {
            JOptionPane.showMessageDialog(this, "Invalid URL regex: " + ex.getDescription(),
                    "EasyHar", JOptionPane.ERROR_MESSAGE);
            return;
        }
        TrafficCollector.Filter filter = new TrafficCollector.Filter(
                inScopeOnly.isSelected(), pattern, withResponseOnly.isSelected());
        String baseName = sources.size() == 1 ? "burp-" + sources.iterator().next().name().toLowerCase(Locale.ROOT).replace('_', '-')
                : "burp-traffic";

        HarExportOptions options = currentOptions();
        worker = runner.run(this, baseName, () -> collector.collect(sources, filter, options.resolveServerIp()), options,
                new HarExportRunner.Listener() {
                    @Override
                    public void onProgress(int done, int total) {
                        progress.setMaximum(Math.max(total, 1));
                        progress.setValue(done);
                        progress.setString(done + " / " + total);
                        status.setText("Exporting...");
                    }

                    @Override
                    public void onFinished(String message, boolean error) {
                        setRunning(false);
                        status.setText(message);
                        if (error) {
                            JOptionPane.showMessageDialog(EasyHarTab.this, message, "EasyHar", JOptionPane.ERROR_MESSAGE);
                        }
                    }
                });
        if (worker != null) {
            setRunning(true);
            status.setText("Collecting items...");
            progress.setValue(0);
            progress.setString("");
        }
    }

    private void setRunning(boolean running) {
        exportButton.setEnabled(!running);
        cancelButton.setEnabled(running);
        if (!running) {
            worker = null;
        }
    }

    private static JPanel section(String title, Component... rows) {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createTitledBorder(title),
                BorderFactory.createEmptyBorder(4, 8, 4, 8)));
        panel.setAlignmentX(Component.LEFT_ALIGNMENT);
        for (Component c : rows) {
            if (c instanceof JComponent jc) {
                jc.setAlignmentX(Component.LEFT_ALIGNMENT);
            }
            panel.add(c);
        }
        return panel;
    }

    private static JPanel row(Component... components) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        for (Component c : components) {
            row.add(c);
        }
        return row;
    }
}
