# EasyHar

Burp Suite extension (Montoya API) that exports captured traffic to **HAR 1.2** files: open them in Chrome DevTools, Firefox, Charles, Fiddler, HAR Analyzer, k6, or any other HAR tool.

## Features

- **EasyHar tab**: bulk-export the traffic Burp stores:
  - Proxy HTTP history
  - Target site map
  - Organizer
- **Right-click → Extensions → EasyHar → Export to HAR** in any tab: Proxy, Target, **Logger**, **Repeater**, **Intruder** results, Scanner, Organizer... Exports exactly the selected items (or the request/response open in a message editor).
- Filters: in-scope only, only items with a response, URL regex.
- Bodies:
  - Removes chunked framing and `gzip` / `deflate` / `br` encodings (brotli is decoded with Burp's `CompressionUtils`).
  - Text bodies are written as-is, using the charset from `Content-Type`.
  - Binary bodies, or text that cannot be decoded losslessly, are written as base64: `content.encoding: "base64"` for responses (standard HAR). Requests use the custom field `postData._encoding: "base64"`, because HAR 1.2 has no encoding field for `postData`.
  - Cookie `Expires` dates are converted to ISO 8601 (both RFC 1123 and the older dashed form). An expiry that cannot be parsed is left out.
  - Optional maximum body size. Bodies are truncated while being decompressed (no OOM on large bodies) at a UTF-8 character boundary, `content.size` keeps the real size, and a `comment` is added. There are also options to leave out request or response bodies.
- HAR fields: `cookies` (with Set-Cookie attributes), `queryString`, `postData.params` (urlencoded), `redirectURL`, `headersSize`/`bodySize`, `timings.wait/receive` from Burp's timing data, `serverIPAddress`.
- Burp metadata goes into custom HAR fields: notes → `comment`, highlight → `_highlight`, tool → `_source`, proxy history id → `_burpId`.
- Export runs in the background, streams the JSON (memory use stays low on large projects), can be cancelled, and writes to a temp file that is moved into place atomically.

## Build

Requires JDK 17+.

```bash
./gradlew build
# -> build/libs/EasyHar-1.0.0.jar
```

## Install

Burp → **Extensions** → **Installed** → **Add** → Extension type **Java** → select `build/libs/EasyHar-1.0.0.jar`.

## Limitations

- The Montoya API cannot list the contents of Repeater tabs, Logger, or Intruder attacks. Select the items there and use the context menu.
- WebSocket messages are not exported (HAR 1.2 has no standard WebSocket representation).
- Organizer and site map items have no timing data in Burp. Their `startedDateTime` comes from the response `Date` header (second precision), or is the export time if there is none, and `timings` are 0.

## Project layout

```
src/main/java/com/easyhar/
├── EasyHarExtension.java          # Burp entry point
├── har/                           # Pure HAR logic (no Burp dependency, unit-tested)
│   ├── JsonStreamWriter.java      # Streaming JSON writer
│   ├── HarModel.java              # Plain request/response/entry records
│   ├── HarBodyCodec.java          # dechunk + decompress + text/base64 rendering
│   ├── HarHttpParsing.java        # cookies, query string, form params
│   ├── HarEntryWriter.java        # entry -> HAR JSON
│   ├── HarFileExporter.java       # log wrapper, temp file, cancel, progress
│   └── HarExportOptions.java
├── burp/
│   ├── MontoyaHarMapper.java      # Montoya objects -> HarModel
│   └── TrafficCollector.java      # Proxy history / site map / organizer + filters
└── ui/
    ├── EasyHarTab.java            # Suite tab
    ├── HarContextMenuProvider.java
    └── HarExportRunner.java       # file chooser + SwingWorker
```
