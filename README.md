# EasyHar: HAR Exporter for Burp Suite

[![Release](https://img.shields.io/github/v/release/trungpv19/EasyHAR)](https://github.com/trungpv19/EasyHAR/releases/latest)
![Burp Suite](https://img.shields.io/badge/Burp%20Suite-Montoya%20API-orange)
![Java](https://img.shields.io/badge/Java-17%2B-blue)
[![License: MIT](https://img.shields.io/badge/License-MIT-green.svg)](LICENSE)

EasyHar is a **HAR Exporter** for Burp Suite: an extension that exports the HTTP traffic Burp has captured to **HAR 1.2** (HTTP Archive) files. You can then open that traffic in Chrome DevTools, Firefox, Charles, Fiddler, Google HAR Analyzer, k6, Postman, or any other tool that reads HAR.

It can export everything Burp stores (Proxy history, Target site map, Organizer). It can also export just the items you select in any Burp tool, including Repeater, Logger and Intruder.

---

## Contents

- [Features](#features)
- [Installation](#installation)
- [Usage](#usage)
- [Export options](#export-options)
- [HAR output](#har-output)
- [Limitations](#limitations)
- [Building from source](#building-from-source)
- [Project layout](#project-layout)
- [License](#license)

---

## Features

| | |
|---|---|
| **Bulk export** | Proxy HTTP history, Target site map and Organizer, alone or combined |
| **Export a selection from any tool** | Right-click in Proxy, Target, Logger, Repeater, Intruder, Scanner or Organizer |
| **Filters** | In-scope only, only items with a response, URL regex |
| **Body decoding** | Removes chunked framing and `gzip` / `deflate` / `br` encoding before writing |
| **Lossless bodies** | Text keeps its charset; binary content is written as base64 |
| **Size limit** | Truncates very large bodies at a UTF-8 character boundary while decompressing, so memory use stays bounded |
| **Burp metadata** | Burp notes become `comment`; highlight, source tool and history id are kept as `_highlight`, `_source`, `_burpId` |
| **Real timestamps** | Uses Burp timing data when it exists, otherwise the response `Date` header |
| **Safe export** | Runs in the background, streams the JSON, can be cancelled, and writes the file atomically (no half-written HAR) |

## Installation

1. Download `EasyHar-x.y.z.jar` from the [latest release](https://github.com/trungpv19/EasyHAR/releases/latest).
2. In Burp Suite, go to **Extensions → Installed → Add**.
3. Set **Extension type** to **Java**, select the jar, and click **Next**.
4. A new **EasyHar** tab appears in Burp's main window.

**Requirements:** Burp Suite Professional or Community 2025.10 or later (Montoya API), Java 17+. Burp's bundled JRE meets the Java requirement.

## Usage

### 1. Export everything from the EasyHar tab

1. Open the **EasyHar** tab.
2. Under **Sources**, tick what to export:
   - **Proxy HTTP history**: everything that went through the proxy, with timing data.
   - **Target site map**: every request/response in the site map.
   - **Organizer**: items you sent to Organizer, along with their notes.
3. Optionally set **Filters** and **Content** options (see [Export options](#export-options)).
4. Click **Export HAR...**, choose where to save the file, and wait for the progress bar to finish. Click **Cancel** to stop the export at any point.

### 2. Export selected items from any tool

1. Select one or more items in **Proxy**, **Target**, **Logger**, **Repeater**, **Intruder** results, **Scanner** or **Organizer**. In Repeater, just leave the request open in the editor.
2. Right-click → **Extensions → EasyHar → Export to HAR (N items)**.
3. Choose a file name. A dialog confirms when the export is done.

The **Content** options set in the EasyHar tab also apply to context-menu exports.

> Burp's API does not expose the contents of Repeater tabs, Logger or Intruder attacks. For those tools, use the context menu.

### Typical uses

- Share a reproducible request flow with developers, who can open it in DevTools.
- Bring Burp traffic into tools that read HAR: k6 load tests, Postman, HAR-to-OpenAPI generators, API diffing tools.
- Archive the traffic captured during a pentest along with your notes, which end up in `comment`.

## Export options

| Option | Default | Description |
|---|---|---|
| In-scope items only | off | Keep only URLs that are in Burp's target scope |
| Only items with a response | off | Leave out requests that never received a response |
| URL regex | empty | Case-insensitive regex matched against the full URL (e.g. `api\.example\.com/v2`) |
| Include request bodies | on | Write `request.postData.text` |
| Include response bodies | on | Write `response.content.text` |
| Decode chunked / gzip / deflate / br bodies | on | Write the decoded body rather than the raw bytes on the wire |
| Max body size (MB) | 10 | Truncate larger bodies (`0` = unlimited); `content.size` still holds the real size |
| Pretty-print JSON | off | Indent the output (larger file, easier to diff) |
| Resolve server IP address | off | Fill `serverIPAddress`. This can trigger a DNS lookup per host, which may be slow when offline |

## HAR output

The output follows [HAR 1.2](http://www.softwareishard.com/blog/har-12-spec/). A shortened example:

```json
{
  "log": {
    "version": "1.2",
    "creator": { "name": "EasyHar", "version": "1.0.0" },
    "pages": [],
    "entries": [
      {
        "startedDateTime": "2026-11-25T07:43:40.000+07:00",
        "time": 45,
        "request": {
          "method": "POST",
          "url": "https://api.example.com/login?next=%2Fhome",
          "httpVersion": "HTTP/2",
          "cookies": [ { "name": "sid", "value": "..." } ],
          "headers": [ { "name": "content-type", "value": "application/x-www-form-urlencoded" } ],
          "queryString": [ { "name": "next", "value": "/home" } ],
          "postData": {
            "mimeType": "application/x-www-form-urlencoded",
            "text": "user=admin&pass=...",
            "params": [ { "name": "user", "value": "admin" } ]
          },
          "headersSize": 412,
          "bodySize": 27
        },
        "response": {
          "status": 302,
          "statusText": "Found",
          "content": { "size": 0, "mimeType": "text/html", "text": "" },
          "redirectURL": "/home"
        },
        "timings": { "blocked": -1, "dns": -1, "connect": -1, "ssl": -1, "send": 0, "wait": 40, "receive": 5 },
        "serverIPAddress": "203.0.113.10",
        "comment": "Burp note",
        "_source": "Proxy",
        "_burpId": 128
      }
    ]
  }
}
```

### How fields are populated

| HAR field | Source |
|---|---|
| `startedDateTime` | Burp timing data → response `Date` header → time of export |
| `time`, `timings.wait/receive` | Burp timing data (`0` when Burp has none) |
| `request.cookies` | `Cookie` headers |
| `response.cookies` | `Set-Cookie` headers, including `path`, `domain`, `expires` (ISO 8601), `httpOnly`, `secure`, `sameSite` |
| `queryString`, `postData.params` | Decoded from the URL / `application/x-www-form-urlencoded` body |
| `content.text` + `content.encoding: "base64"` | Binary responses, or text that cannot be decoded losslessly |
| `postData._encoding: "base64"` | Binary request bodies. HAR 1.2 has no standard field for this, so a custom field is used |
| `content.size` / `content.compression` | Decoded size / bytes saved by `Content-Encoding` |
| `serverIPAddress` | Resolved IP of the target host (only with **Resolve server IP address** on) |
| `comment` | Burp notes (Proxy history / Organizer annotations) |
| `_highlight`, `_source`, `_burpId` | Burp highlight colour, source tool, Proxy history # / Organizer id |
| `response.status: 0` + `_error` | Request with no recorded response |

## Limitations

- **Repeater, Logger and Intruder** cannot be listed through the Montoya API. Use the right-click export for those tools.
- **WebSocket** messages are not exported, because HAR 1.2 has no standard way to represent them.
- **Organizer and site map** items carry no timing data in Burp. `startedDateTime` falls back to the response `Date` header (second precision), and `timings` are `0`. Export from Proxy history to get real timings.
- **Brotli** is decoded with Burp's own `CompressionUtils`; other content encodings are left as is and written as base64.
- A HAR file contains **everything in the traffic**: cookies, tokens, credentials. Treat exported files as sensitive.

## Building from source

Requires JDK 17+. The Gradle wrapper is included.

```bash
git clone https://github.com/trungpv19/EasyHAR.git
cd EasyHAR
./gradlew build          # compile + run tests
# -> build/libs/EasyHar-1.0.0.jar
```

The Montoya API is a `compileOnly` dependency (Burp provides it at runtime), so the jar has no third-party dependencies.

Run only the tests:

```bash
./gradlew test
```

## Project layout

```
src/main/java/com/easyhar/
├── EasyHarExtension.java          # Burp entry point (tab, context menu, unload handler)
├── har/                           # Pure HAR logic, no Burp dependency, unit-tested
│   ├── JsonStreamWriter.java      # Streaming JSON writer
│   ├── HarModel.java              # Plain request/response/entry records
│   ├── HarBodyCodec.java          # Content decoding + text/base64 rendering
│   ├── BodyBytes.java             # Dechunking, bounded reads, UTF-8-safe truncation
│   ├── HarHttpParsing.java        # Cookies, query string, form params, HTTP dates
│   ├── HarEntryWriter.java        # Entry -> HAR JSON
│   ├── HarFileExporter.java       # Log wrapper, temp file + atomic move, cancel, progress
│   └── HarExportOptions.java
├── burp/
│   ├── MontoyaHarMapper.java      # Montoya objects -> HarModel
│   └── TrafficCollector.java      # Proxy history / site map / Organizer + filters
└── ui/
    ├── EasyHarTab.java            # Suite tab
    ├── HarContextMenuProvider.java
    └── HarExportRunner.java       # File chooser + background worker
```

## License

[MIT](LICENSE)
