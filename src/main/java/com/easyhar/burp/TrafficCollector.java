package com.easyhar.burp;

import burp.api.montoya.MontoyaApi;
import burp.api.montoya.http.message.HttpRequestResponse;
import burp.api.montoya.organizer.OrganizerItem;
import burp.api.montoya.proxy.ProxyHttpRequestResponse;
import com.easyhar.har.HarModel;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Pulls traffic from Burp's stores and returns lazy HAR entry suppliers
 * (request/response bytes are only copied when the entry is written).
 */
public final class TrafficCollector {

    /** Burp tabs whose traffic can be enumerated through the Montoya API. */
    public enum Source {
        PROXY_HISTORY("Proxy HTTP history"),
        SITE_MAP("Target site map"),
        ORGANIZER("Organizer");

        private final String label;

        Source(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    /**
     * @param urlPattern optional regex matched (find) against the full URL, null = all
     */
    public record Filter(boolean inScopeOnly, Pattern urlPattern, boolean withResponseOnly) {

        public static Filter none() {
            return new Filter(false, null, false);
        }
    }

    private final MontoyaApi api;

    public TrafficCollector(MontoyaApi api) {
        this.api = api;
    }

    /** @param resolveIp fill serverIPAddress via HttpService.ipAddress() (may hit DNS) */
    public List<Supplier<HarModel.Entry>> collect(Set<Source> sources, Filter filter, boolean resolveIp) {
        List<Supplier<HarModel.Entry>> out = new ArrayList<>();
        if (sources.contains(Source.PROXY_HISTORY)) {
            for (ProxyHttpRequestResponse item : api.proxy().history()) {
                if (accept(item.request().url(), item.hasResponse(), filter)) {
                    out.add(() -> MontoyaHarMapper.fromProxy(item, resolveIp));
                }
            }
        }
        if (sources.contains(Source.SITE_MAP)) {
            addAll(out, api.siteMap().requestResponses(), "Target", filter, resolveIp);
        }
        if (sources.contains(Source.ORGANIZER)) {
            for (OrganizerItem item : api.organizer().items()) {
                if (accept(item.request().url(), item.hasResponse(), filter)) {
                    out.add(() -> MontoyaHarMapper.fromRequestResponse(item, "Organizer", item.id(), resolveIp));
                }
            }
        }
        return out;
    }

    /** Wraps items selected in any Burp tab (context menu); no filtering applied. */
    public List<Supplier<HarModel.Entry>> fromSelection(List<HttpRequestResponse> items, String source,
                                                        boolean resolveIp) {
        List<Supplier<HarModel.Entry>> out = new ArrayList<>(items.size());
        addAll(out, items, source, Filter.none(), resolveIp);
        return out;
    }

    private void addAll(List<Supplier<HarModel.Entry>> out, List<HttpRequestResponse> items,
                        String source, Filter filter, boolean resolveIp) {
        for (HttpRequestResponse item : items) {
            if (item != null && item.request() != null && accept(item.request().url(), item.hasResponse(), filter)) {
                out.add(() -> MontoyaHarMapper.fromRequestResponse(item, source, -1, resolveIp));
            }
        }
    }

    private boolean accept(String url, boolean hasResponse, Filter filter) {
        if (filter.withResponseOnly() && !hasResponse) {
            return false;
        }
        if (filter.urlPattern() != null && (url == null || !filter.urlPattern().matcher(url).find())) {
            return false;
        }
        return !filter.inScopeOnly() || (url != null && api.scope().isInScope(url));
    }
}
