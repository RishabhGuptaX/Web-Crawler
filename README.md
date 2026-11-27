# Advanced Web Crawler with Intelligent Deduplication

A Java 17+ Maven application that crawls permitted public websites using breadth-first scheduling, concurrent fetching within depth layers, exact URL reservations backed by a Bloom filter, SHA-256 content fingerprints, robots.txt policies, per-host politeness, and an end-of-crawl HTML dashboard.

> **Scope and safety:** This is an educational single-machine crawler for websites you own or are explicitly authorized to crawl. It does not bypass authentication, access controls, robots rules, CAPTCHAs, or rate limits. Public-address checks reduce SSRF risk, but Java's standard `HttpClient` does not pin the DNS address validated before connection; deploy with outbound network restrictions as an additional control.

## Feature overview

- **BFS scheduling:** FIFO frontier with an explicit depth on every URL. All pages at depth `d` finish before any page at `d + 1` is started.
- **Parallel fetching:** fixed worker pool and bounded `ArrayBlockingQueue`; fetches run concurrently only within the current BFS layer. A per-host semaphore caps simultaneous requests and a start-to-start delay controls request rate.
- **URL normalization:** HTTP(S)-only URIs, lowercased scheme/host, IDN ASCII conversion where available, removal of fragments/default ports, dot-segment normalization, relative-link resolution, and query preservation.
- **Domain scope:** exact host matching by default. Subdomains and additional hosts must be explicitly enabled/configured.
- **Intelligent deduplication:** a Bloom filter accelerates membership checks; a concurrent exact set is always the correctness authority. Reservation uses atomic `Set.add` semantics.
- **Content deduplication:** SHA-256 of extracted visible text after whitespace collapse (case preserved). Text storage is capped per page and by a run-wide retention budget; fingerprints are computed before the run-wide retention budget trims stored snippets.
- **Robots and politeness:** `crawler-commons` robots rules, cached per origin; network/5xx/redirect failures fail closed; 404 permits crawling; other 4xx responses are conservatively denied. The robots crawl-delay is combined with the configured per-host request delay. Both concurrent in-flight requests and request-start rate are capped per hostname, including requests across schemes and ports.
- **HTTP safety:** timeouts, bounded retries for selected transient conditions, jittered exponential backoff, manual redirect validation, response-size limits, content-type checks, and public IP resolution checks on every request/redirect.
- **Reports/UI:** pages CSV, keyword-match CSV, SQLite persistence, and a responsive warm ivory/white dashboard with an antique-gold gradient hero, gold-accented KPI cards, searchable pages, page details, keyword hits, depth/status breakdown, and a directed crawl graph.
- **Visual Intelligence (optional):** extracts image references from crawled HTML, restricts downloads to configured public hosts, caps each image at 2 MB, validates MIME type and file signatures, fingerprints images with SHA-256, and optionally analyzes a small daily batch through Groq Vision. Generates HTML, JSON and CSV reports. Core crawling works without Groq.
- **Goal-based workflows:** reusable `general`, `monitor`, `extract`, `audit` and `research` profiles that can be combined or extended with local JSON profile files.
- **Website Watchtower:** cross-run page snapshots, optional CSS-region monitoring, include/exclude keyword rules, minimum-change thresholds, CSV/JSON/HTML reports and optional HTTPS webhook alerts. Recurring local run scripts are included.
- **Data Extraction Studio:** user-defined CSS selector recipes extract text, HTML or attributes from archived HTML into CSV/JSON without a second page fetch. A browser-side recipe builder downloads reusable JSON recipes.
- **Website Health Audit:** deterministic checks for missing titles, descriptions, H1 headings, image alt attributes, canonical links, duplicate content and fetched internal 404/410 links.
- **Bounded HTML archive:** successful responses are stored locally for repeatable extraction/auditing, with an 80 MB output-directory budget and per-response cap.
- **CLI:** interactive setup wizard and noninteractive command-line mode.
- **Testing:** JUnit 5 unit tests and deterministic integration tests using the JDK's local `HttpServer`.

## Requirements

- JDK 17 or newer (the Java source is checked with `javac --release 17`; the authoring environment has JDK 21)
- Maven 3.9 or newer
- Internet connectivity on the first Maven build to retrieve dependencies

## Technology stack

| Layer | Technology |
|---|---|
| Language/runtime | Java 17+ (records, modern `java.net.http.HttpClient`, concurrency utilities) |
| Build | Maven; compiler release 17; executable shaded JAR |
| HTML parsing | Jsoup 1.24.1 |
| Robots policy | crawler-commons 1.6 |
| HTTP/concurrency | JDK `HttpClient`, `ExecutorService`, `ExecutorCompletionService`, bounded `ArrayBlockingQueue`, semaphores |
| URL deduplication | Atomic Bloom filter + exact `ConcurrentHashMap.newKeySet()` |
| Content deduplication | JDK SHA-256 `MessageDigest` |
| Persistence | SQLite JDBC 3.54.1.0 |
| JSON / AI integration | Jackson 2.20.1; Groq-compatible HTTP API via Java HttpClient |
| Optional multimodal analysis | Configurable Groq vision model; disabled by default |
| Logging | SLF4J API with SLF4J 2.0.19 with Logback Classic 1.6.8 |
| Tests | JUnit Jupiter 5.13.4 and JDK local `HttpServer` integration tests |
| Reports/UI | UTF-8 CSV and self-contained HTML/CSS/JavaScript; no frontend build system |

### Illustrative interactive session

This is an example of the wizard flow, not a captured run or a performance result:

```text
=== Advanced Web Crawler setup ===
Seed URLs, comma-separated [https://example.com]: https://docs.example.com
Maximum crawl depth [2]: 2
Maximum scheduled URLs [100]: 40
Worker threads [4]: 4
Maximum concurrent requests per host [2]: 2
Additional allowed hostnames, comma-separated (optional):
Include subdomains? [y/N]: n
Treasure Hunt keyword or phrase (optional): java
Output directory [reports]: reports
Minimum delay between requests to a hostname, ms [750]: 750
Request timeout, seconds [12]: 12
Maximum retries [2]: 2
...
Configuration summary
Start crawl? [Y/n]: y
```

## Quick start

```bash
mvn clean test
mvn package
mvn exec:java
```

`mvn exec:java` without arguments opens the interactive wizard. The wizard asks for seed URLs, depth/page/thread limits, explicit extra hostnames, subdomain policy, keyword, output directory, minimum per-host delay, and timeout. It prints the configuration and asks before starting.

The `package` phase creates an executable dependency-inclusive JAR:

```bash
java -jar target/advanced-web-crawler-1.2.0.jar --seed https://example.com --depth 2 --max-pages 100
```

## Noninteractive usage

```bash
mvn exec:java -Dexec.args="--seed https://example.com --depth 2 --max-pages 100 --threads 4 --per-host-concurrency 2 --delay-ms 750 --timeout-sec 12 --retries 2 --bloom-capacity 250000 --bloom-fpp 0.01 --keyword java --output reports"
```

Multiple seeds and explicit domains:

```bash
mvn exec:java -Dexec.args="--seeds https://example.com,https://docs.example.net --allow-domain docs.example.net --include-subdomains --depth 3 --max-pages 250 --threads 6 --delay-ms 1000 --keyword internship --output reports"
```

Options:

| Option | Default | Meaning |
|---|---:|---|
| `--seed URL` | required | One seed URL |
| `--seeds URL1,URL2` | — | Multiple seed URLs |
| `--depth N` | `2` | Maximum link depth (seed depth is 0) |
| `--max-pages N` | `100` | Hard cap on total URLs reserved/scheduled |
| `--threads N` | `4` | Worker threads, 1–128 |
| `--per-host-concurrency N` | `2` | Maximum simultaneous requests to one hostname (shared across schemes and ports); must not exceed worker count |
| `--allow-domain host1,host2` | seed hosts | Additional allowed hostnames, without scheme/path |
| `--include-subdomains` | off | Explicitly allow subdomains of configured hosts |
| `--keyword TEXT` | empty | Case-insensitive Treasure Hunt phrase |
| `--output DIR` | `reports` | CSV and dashboard output folder |
| `--delay-ms N` | `750` | Minimum delay between requests to a hostname |
| `--timeout-sec N` | `12` | HTTP request/connect timeout |
| `--retries N` | `2` | Retry count for transient I/O and selected HTTP statuses |
| `--max-redirects N` | `5` | Maximum manual redirects |
| `--max-response-bytes N` | `2097152` | Maximum downloaded response body size |
| `--max-text-chars N` | `250000` | Maximum extracted text characters considered per page |
| `--max-total-text-chars N` | `10000000` | Run-wide cap on text retained in memory/SQLite/dashboard |
| `--bloom-capacity N` | `250000` | Expected unique URL reservations for Bloom sizing (1–50,000,000) |
| `--bloom-fpp P` | `0.01` | Bloom target false-positive probability (0.000001–0.5) |
| `--sqlite FILE` | `data/crawler.db` | SQLite file path |
| `--no-sqlite` | off | Disable SQLite persistence |
| `--help` | — | Print usage |

`run.sh` and `run.bat` build the project and launch the executable JAR. On macOS/Linux:

```bash
chmod +x run.sh
./run.sh --seed https://example.com --depth 1 --max-pages 25
```

On Windows:

```bat
run.bat --seed https://example.com --depth 1 --max-pages 25
```

## Output files

After a crawl, the configured output directory contains:

- `index.html` — static end-of-crawl dashboard; open it in a normal browser.
- `pages.csv` — metadata and status for every page processed in this run.
- `treasure-hunt.csv` — matching page URLs/titles/snippets (header-only when the keyword is empty or there are no hits).
- `visual-intelligence.html` — optional visual gallery or a setup guide when Groq Vision is disabled.
- `visual-intelligence.json` and `visual-intelligence.csv` — optional structured image analysis results.
- `media/` — locally stored, validated image assets when vision analysis is enabled.

The pages CSV columns are `url`, `final_url`, `title`, `http_status`, `status`, `depth`, `fetch_duration_ms`, `fingerprint`, `duplicate_content`, `outgoing_links`, `retries`, `error`, and `crawl_timestamp`. The keyword CSV columns are `url`, `title`, `depth`, and `snippet`.

SQLite data is written to `data/crawler.db` by default. The repository uses unique URL and source-target edge constraints. Each page row and its outgoing edge batch are committed in one SQLite transaction. Current SQLite storage is persistence for crawl records, not crash-resume orchestration; repeated crawls of a URL replace that URL's stored page row.

## Architecture

```mermaid
flowchart TD
    A[CLI / Setup Wizard] --> B[Config Validator]
    B --> C[URL Normalizer + Domain Scope]
    C --> D[Exact URL Reservation + Bloom Filter]
    D --> E[FIFO BFS Frontier]
    E --> F[Depth-Layer Coordinator]
    F --> G[Bounded Worker Pool]
    G --> H[Public-IP / Robots / Host Politeness]
    H --> I[HTTP Fetcher + Retry + Redirect Validation]
    I --> J[Jsoup Parser]
    J --> K[SHA-256 Fingerprints]
    K --> L[Page Results + Metrics + Directed Edges]
    L --> F
    L --> M[SQLite Repository]
    L --> N[CSV + Treasure Hunt + HTML Dashboard]
```

### Concurrency model

The coordinator owns the BFS frontier and is the only component that schedules newly discovered URLs. It drains a complete depth layer, submits the layer in bounded chunks, and waits for each chunk's completion before scheduling the next depth. This keeps the BFS depth guarantee while allowing multiple page requests at the same depth to overlap. Completion order within a layer can vary; the order of pages at the same depth is therefore not deterministic. The exact URL store is thread-safe, so workers and future extensions can safely consult it.

Per-host politeness is enforced by a shared host limiter combining a fair semaphore and synchronized request-start schedule. The semaphore bounds simultaneous requests to one hostname (across HTTP/HTTPS and ports); the delay spaces out request starts even when workers are available. Robots rules are cached by origin and read before each page request; every redirect is checked against the scope, resolved addresses, robots policy, concurrency cap, and host delay before it is followed.

## DSA and complexity

- **BFS:** FIFO queue gives breadth-first order. With `V` fetched/discovered vertices and `E` in-scope hyperlinks, graph traversal overhead is `O(V + E)` when hash operations are average `O(1)`.
- **Exact deduplication:** concurrent hash set `add`/lookup is average `O(1)` and gives an exact answer. The successful `add` is the atomic reservation point.
- **Bloom filter:** `m = -n ln(p) / (ln 2)^2` bits and `k = (m/n) ln 2` hash positions for expected insertions `n` and false-positive target `p`. Each membership query is `O(k)`. A positive result is only “possibly seen”; exact membership is checked before dropping a URL. Bloom false positives may consume extra exact-set work but do not cause false URL drops.
- **Content fingerprint:** SHA-256 is linear in normalized extracted text length (up to the per-page extraction limit). Equal fingerprints are strong evidence that the chosen normalized text representations match; they do not prove two URLs are semantically or canonically equivalent. The run-wide retention budget limits stored text without changing the fingerprint already computed for that page.
- **Fetch cost:** real throughput is usually dominated by network latency, server response time, per-host concurrency/rate limits, retries, body size, and parsing rather than queue operations.

## Security and ethical crawling

1. Only crawl public or authorized content. The crawler uses an identifying user-agent and honors robots.txt.
2. Only HTTP(S) is accepted; fragments are removed, query parameters are retained.
3. URL user-info and unsupported schemes are rejected.
4. Hosts are checked against the configured scope. Subdomains are not implicitly allowed.
5. Each page and redirect target is resolved and rejected if any returned address is loopback, link-local, private, multicast, or in selected special-use/transition ranges. `localhost`, `.localhost`, and `.local` hostnames are rejected.
6. DNS rebinding remains a residual risk because the standard Java HTTP client performs its own hostname resolution after validation. Use an egress firewall/proxy that blocks private and metadata ranges for high-assurance environments.
7. Robots retrieval failures fail closed. A 404 is treated as no published rules; other 4xx and network/3xx/5xx failures are denied by this implementation's conservative policy.
8. HTML page text is embedded in the report as escaped JSON and inserted using `textContent`; crawled markup is never inserted as executable HTML.
9. CSV fields are quoted/escaped and values beginning with spreadsheet formula characters are prefixed with an apostrophe.

## Dashboard screenshots

No screenshot is bundled because the full Maven application could not be executed in the authoring environment (Maven was unavailable). The crawler generates `reports/index.html` after a real local run; use that generated page for a genuine project screenshot rather than a fabricated mockup.

## Tests

```bash
mvn clean test
```

Tests cover URL normalization/query preservation/IDN/IPv6, CLI/config parsing, exact and concurrent URL reservation, Bloom membership, domain scope, private-address rejection, per-host concurrency limits, content fingerprinting, HTML parsing/base href handling, graph cycles, Treasure Hunt, CSV escaping/formula injection, dashboard script-breakout encoding, robots blocking, BFS depth boundaries, page limits, duplicate content, retries, and redirect scope validation. Integration tests use the JDK local HTTP server; they do not depend on third-party websites.

## Known limitations

- The dashboard is a generated static snapshot, not a live-updating UI.
- This is a single-machine crawler. There is no distributed scheduler or REST service.
- DNS resolution cannot be pinned by the standard `HttpClient`; use network egress controls for stronger SSRF protection.
- Robots.txt redirect chains are not followed; a redirect response for robots.txt fails closed.
- SQLite stores page/edge records, but no run-level history schema, crash-safe queue checkpoint, or resume workflow has been implemented.
- There is no JavaScript browser rendering; Jsoup parses the returned HTML response.
- Sitemaps, ONNX/model features, and distributed crawling are outside the current scope.

## Roadmap

1. Core BFS, URL normalization, exact deduplication — implemented.
2. Bloom filter, fingerprints, concurrent workers, retries, robots and politeness — implemented.
3. Wizard, Treasure Hunt, graph, metrics, CSV and dashboard — implemented.
4. SQLite persistence — implemented as page/edge storage; run history and safe resume remain future work.
5. REST API and job management — future enhancement.
6. Sitemap discovery and richer indexing — future enhancement.
7. Docker packaging — Dockerfile included; performance benchmarking and deployment monitoring remain future work.
8. Distributed crawling — defer until single-machine behavior is benchmarked and measured.

## Resume-ready project description

**Advanced Web Crawler with Intelligent Deduplication | Java 17, Maven, Jsoup, crawler-commons, SQLite, JUnit 5** — Built a configurable BFS web crawler with depth-layer concurrency, bounded HTTP fetching, robots.txt compliance, per-host politeness, redirect/domain/IP validation, atomic URL deduplication using a Bloom filter plus exact set, SHA-256 content fingerprinting, SQLite persistence, CSV exports, keyword search, and an interactive static HTML crawl dashboard.

Only retain claims that you can explain and demonstrate from the implementation. Do not add performance metrics until you have benchmarked the crawler on a controlled local test corpus.

## Visual Intelligence (optional Groq Vision)

The crawler discovers `img[src]`, lazy-loaded `img[data-src]`, and the first `srcset` candidate on successfully parsed pages. Visual analysis is **off by default** and never required for ordinary crawling.

Set environment variables before launching:

**macOS/Linux**
```bash
export CRAWLER_VISION_ENABLED=true
export GROQ_API_KEY="your-groq-api-key"
export GROQ_VISION_MODEL="qwen/qwen3.8-27b"
export CRAWLER_VISION_MAX_IMAGES=10
export CRAWLER_VISION_DAILY_LIMIT=10
mvn exec:java -Dexec.args="--seed https://your-authorized-site.example --depth 2 --max-pages 40"
```

**Windows PowerShell**
```powershell
$env:CRAWLER_VISION_ENABLED="true"
$env:GROQ_API_KEY="your-groq-api-key"
$env:GROQ_VISION_MODEL="qwen/qwen3.8-27b"
$env:CRAWLER_VISION_MAX_IMAGES="10"
$env:CRAWLER_VISION_DAILY_LIMIT="10"
mvn exec:java -Dexec.args="--seed https://your-authorized-site.example --depth 2 --max-pages 40"
```

Never commit a real API key. `GROQ_API_KEY` is read only by the Java backend and is never placed in dashboard HTML or browser JavaScript.

### Free-tier safeguards and limitations
- Disabled unless `CRAWLER_VISION_ENABLED=true` **and** `GROQ_API_KEY` are both present.
- Default maximum: 10 image analyses per crawl; configurable up to 30 with `CRAWLER_VISION_MAX_IMAGES`.
- A local UTC-day counter in the output folder limits API calls to 10/day by default; configurable up to 100 with `CRAWLER_VISION_DAILY_LIMIT`. This is a local guard, not a view of actual Groq account quota.
- Images are limited to 2 MB each and accepted only for JPEG, PNG, WebP or GIF with matching file signatures.
- Images must be on explicitly allowed crawl hosts and pass public-address validation. Redirects are not followed for image downloads.
- SHA-256 fingerprints avoid repeated analysis of identical image bytes within a run.
- Vision output is untrusted model output; it is displayed as escaped text, not executable markup.
- The default model is configurable. Verify the currently available model ID and your account's free-tier limits in the Groq Console before use. If the model is unavailable to your account, set `GROQ_VISION_MODEL` to a vision model you can access.
- Groq rate limits, model availability and API response formats can change. HTTP 429 and provider errors are reported as skipped media records; they do not fail the completed crawl.

Outputs:
- `reports/visual-intelligence.html` — visual gallery and descriptions.
- `reports/visual-intelligence.json` — structured analysis results.
- `reports/visual-intelligence.csv` — spreadsheet-friendly export.
- `reports/media/` — validated, locally stored image files.

When vision is disabled, the dashboard link still opens a setup page explaining how to enable it.

## Dashboard design
The generated dashboard uses a responsive warm ivory, pearl-white and antique-gold design system, with a deep-gold gradient hero, gold-accented KPI cards, clear section navigation, accessible contrast, responsive tables and a cream graph canvas. The Visual Intelligence gallery and disabled-state page share the same palette. Reports are generated end-of-crawl snapshots, not live-updating web applications.

## Verification notes
See [`docs/verification-report.md`](docs/verification-report.md) for exact checks completed and checks that still require a Maven-enabled machine.

Run `mvn clean test` and `mvn package` on a machine with JDK 17+ and Maven 3.9+ and internet access for first-time dependency resolution. The authoring environment used for this ZIP did not have Maven installed, so a full Maven dependency build and JUnit execution could not be verified here. Do not interpret source inspection or ZIP validation as a successful Maven test run.

## User-focused workflow profiles (1.2.0)

The crawler now supports reusable goal profiles layered on top of the same Java BFS engine. Profiles can be combined:

```bash
# List built-in and user-defined profiles
mvn exec:java -Dexec.args="--list-profiles"

# Compare snapshots between runs
mvn exec:java -Dexec.args="--seed https://your-authorized-site.example --profile monitor"

# Extract structured fields from archived HTML using a CSS selector recipe
mvn exec:java -Dexec.args="--seed https://your-authorized-site.example --profile extract --recipe examples/extraction-recipes/internship-listings.json"

# Run technical checks on crawled pages
mvn exec:java -Dexec.args="--seed https://your-authorized-site.example --profile audit"

# Combine modules
mvn exec:java -Dexec.args="--seed https://your-authorized-site.example --profile monitor,extract,audit --recipe examples/extraction-recipes/internship-listings.json"
```

Profiles: `general`, `monitor`, `extract`, `audit`, and `research`. Add custom profile JSON files under `data/profiles/`; example JSON is under `examples/profiles/`.

### Watchtower and recurring runs

Monitoring stores snapshots in `data/monitoring/page-snapshots.json` between executions. The first run creates a baseline without alerting; later runs compare page fingerprints and use optional include/exclude keyword rules from `data/monitoring-rules.json`. Copy `data/monitoring-rules.example.json` to that path to customize the filters. Set `CRAWLER_ALERT_WEBHOOK_URL` to an HTTPS webhook you control to send matched change alerts. The webhook host must resolve to public IP addresses.

For periodic checks, use `watch.sh` or `watch.bat`. The default interval is six hours; set `CRAWLER_WATCH_INTERVAL_SECONDS` (minimum 60) and optionally `CRAWLER_WATCH_PROFILE`. These launchers rerun the monitor crawl; they are not a cloud scheduler.

### Data Extraction Studio

HTML snapshots are archived under `reports/html-snapshots/` with an 80 MB cap per output directory and the configured per-response cap. The extraction service reads the archived HTML and does not fetch pages a second time. Recipes define a field name, CSS selector, attribute (`text`, `html` or an attribute such as `href`), `multiple`, `required` and an optional Java regex. See `examples/extraction-recipes/` and `docs/user-workflows.md`.

Outputs: `extracted-data.csv`, `extracted-data.json`, `extraction-studio.html`.

### Website Health Audit

The audit checks document title, meta description, H1 presence, missing image `alt` attributes, canonical link presence, duplicate text fingerprints and links to fetched internal pages that returned 404/410. Outputs: `website-audit.csv`, `website-audit.json`, `website-audit.html`. It is not a full SEO, WCAG or legal compliance certification.

### Generated pages

The gold/ivory dashboard links to `profiles.html`, `monitoring.html`, `extraction-studio.html`, `website-audit.html` and `visual-intelligence.html`. All are generated reports. The dashboard and workflow pages are static end-of-run reports, not live web applications. See `docs/user-workflows.md` for module details, security boundaries and limitations.
