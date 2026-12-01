package com.easyhar.har;

/**
 * User-selectable knobs for building HAR content.
 *
 * @param includeResponseBodies write response bodies into content.text
 * @param includeRequestBodies  write request bodies into postData.text
 * @param decodeBodies          undo chunked + gzip/deflate/br encodings before writing
 * @param maxBodyBytes          bodies above this size are truncated (<= 0 means unlimited)
 * @param prettyPrint           indent the output JSON
 * @param resolveServerIp       fill serverIPAddress (may trigger DNS lookups, so off by default)
 */
public record HarExportOptions(boolean includeResponseBodies, boolean includeRequestBodies,
                               boolean decodeBodies, long maxBodyBytes, boolean prettyPrint,
                               boolean resolveServerIp) {

    public static HarExportOptions defaults() {
        return new HarExportOptions(true, true, true, 10L * 1024 * 1024, false, false);
    }
}
