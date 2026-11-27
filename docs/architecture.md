# Architecture and Concurrency Model

## Component map

```mermaid
flowchart TD
    A[Interactive Wizard / CLI] --> B[Config Validator]
    B --> C[URL Normalizer + Domain Scope]
    C --> D[Deduplication: Bloom + exact set]
    D --> E[FIFO Crawl Frontier]
    E --> F[Depth-Layer Coordinator]
    F --> G[Bounded Worker Pool]
    G --> H[Public-IP Validation]
    H --> I[Robots Service + Host Rate Limiter]
    I --> J[HTTP Client: retry / redirect / body cap]
    J --> K[Jsoup Parser]
    K --> L[Text Budget + SHA-256]
    L --> M[Page Results / Edges / Metrics]
    M --> N[SQLite or In-memory Repository]
    M --> O[CSV / Treasure Hunt / Dashboard]
```

## Responsibility boundaries

| Component | Responsibility | Shared state |
|---|---|---|
| `CommandLineRunner`, `CrawlerWizard` | Parse inputs and collect settings | None |
| `ConfigValidator` | Validate bounds, normalize allowed hosts, add seed hosts to scope | None |
| `UrlNormalizer` | Canonical HTTP(S) URI identity; resolve relative links | Stateless |
| `DomainScope` | Exact-host or explicit-subdomain authorization | Immutable host set |
| `CrawlCoordinator` | Own the BFS loop, page limit, depth barrier, result processing and graph edges | Frontier, discovered set, fingerprint owners, coordinator metrics |
| `CrawlFrontier` | FIFO storage of URL/depth pairs | Synchronized deque |
| `DeduplicationService` | Atomic URL reservation with Bloom pre-check and exact authority | Concurrent set, Bloom bit array, counters |
| `HttpPageFetcher` | Request lifecycle, redirects, retries, response cap, content type | Shared `HostRateLimiter`, robots cache |
| `RobotsService` | Fetch and parse `robots.txt`; cache policy by origin | Concurrent policy cache |
| `HostRateLimiter` | Enforce per-host concurrency and request-start spacing | Semaphore and monotonic-time schedule per hostname |
| `HtmlParser` | Parse HTML, resolve `<base>` and extract links/text | Stateless |
| `TextRetentionBudget` | Cap retained text across one crawl | Atomic remaining-character budget |
| `CrawlMetrics` | Low-contention counters and gauges | `LongAdder`, concurrent maps and atomics |
| `CrawlRepository` | Persist pages and edges | SQLite connection or in-memory collections |
| `CsvReporter`, `DashboardGenerator` | Generate static reports safely | None |

## BFS depth barrier

The frontier stores `UrlDepth(url, depth)` entries in FIFO order. The coordinator drains all entries at depth `d`, submits them to a fixed worker pool, and waits for every submitted task in the current chunk. It can submit multiple bounded chunks at depth `d`, but does not schedule any `d + 1` work until every page in the current layer has completed and its outgoing links have been processed.

Concurrency is therefore **within a depth layer**, not across depth layers. Completion order within one layer is nondeterministic. This design deliberately favours correct breadth-first depth boundaries over maximum pipeline utilization. It also avoids allowing a fast parent to cause a grandchild to be fetched while a slower sibling at the parent depth is still running.

The pool has a fixed number of workers and an `ArrayBlockingQueue`. Submission is made in chunks no larger than twice the worker count, so the coordinator never floods the executor with the complete frontier. The crawl's page limit bounds the number of unique reserved URLs. Cancellation stops new layers after the current submitted layer has drained.

## URL identity and scheduling

1. Parse with `URI`; accept only HTTP and HTTPS.
2. Reject user-info and invalid authorities/ports.
3. Convert internationalized hostnames to IDN ASCII; lowercase scheme/host.
4. Remove fragments and default ports; normalize dot segments.
5. Preserve the raw query string and its order.
6. Check domain scope and public-address policy.
7. Atomically reserve the normalized ASCII URI in the exact store before enqueuing it.

The Bloom filter never decides that a URL is a duplicate on its own. A Bloom positive is checked against the exact set; a Bloom negative proceeds to the exact set's atomic `add`, which also handles a concurrent reservation race.

## HTTP and robots policy

The JDK `HttpClient` has automatic redirects disabled. `HttpPageFetcher` handles redirects manually and rechecks scope and resolved IP addresses before following the target. The next iteration then checks the target's robots policy and host rate limiter before the request. Redirect loops and excess redirects fail cleanly.

`RobotsService` caches one policy per origin. A successful `robots.txt` response is parsed by crawler-commons; 404 allows access. Network errors, redirects, oversized robots files, 5xx responses and other 4xx responses are denied conservatively. This implementation does not follow redirects for `robots.txt`; it fails closed instead. The robots crawl-delay, when present, is combined with the configured minimum delay.

`HostRateLimiter` uses a fair semaphore to cap concurrent requests to the same hostname (across schemes and ports) and a synchronized monotonic-time schedule to keep request starts apart. The same limiter is used for the robots request and page requests.

## Content and reports

The parser extracts title, visible text, and directed links. Per-page extracted text is capped, and `TextRetentionBudget` applies a second run-wide cap to stored text. The fingerprint is computed from the per-page text after whitespace collapse and before the run-wide storage budget trims retained text. SQLite stores page metadata/text and source-target edges. SQLite data is persistent across executions, but the queue is not checkpointed and there is no automatic crash-resume.

The HTML dashboard is a generated static snapshot. Its data is JSON-escaped before being embedded in the script; page content is inserted with `textContent`, never `innerHTML`. The graph includes directed edges and can include discovered targets that were not fetched due to depth/page limits. The graph is capped for readability.

## Failure and shutdown behavior

- Permanent 4xx responses are not retried.
- Selected transient statuses (408, 425, 429, 500, 502, 503, 504) and I/O errors receive bounded retries.
- Backoff is exponential, capped, and jittered; a valid `Retry-After` is honoured up to the cap.
- Oversized bodies are closed and reported; the page is not parsed.
- Non-HTML content is skipped.
- Robots retrieval failures fail closed.
- Shutdown stops new depth layers, drains submitted work, then shuts down the worker pool.

## Security boundaries

Private, loopback, link-local, multicast, and selected special-use IP ranges are blocked for both seeds and each redirect target. `localhost`, `.localhost`, and `.local` are blocked. This is defence in depth, not a perfect SSRF boundary: Java's standard `HttpClient` resolves the host separately from the preflight DNS check, so DNS rebinding cannot be fully prevented by this code alone. Use egress firewall rules or an outbound proxy that denies private and metadata address ranges for higher assurance.

## Optional multimodal extension

After the crawl's HTML parsing stage, image candidates are collected separately from hyperlink edges. `HttpPageFetcher.fetchMedia` reuses the same domain allowlist, public-address validation, robots cache, per-host concurrency semaphore and request-start delay as normal page fetching. It does not follow image redirects. `MediaIntelligenceService` then applies byte/type/signature limits, hashes image bytes, and—only when explicitly enabled—calls Groq Vision from the Java backend. Image analysis is optional and never blocks ordinary crawling. Outputs are a local image gallery plus JSON and CSV reports.

## Reporting UI

`DashboardGenerator` writes a self-contained responsive report with a warm ivory/white and antique-gold palette, deep-gold gradient hero, section navigation, gold-accented KPI cards, searchable page table, crawl graph and engineering metrics. `MediaIntelligenceService` writes the companion visual gallery and disabled-state setup page using the same ivory/gold palette. Both are static end-of-run reports, not live dashboards; no API key is sent to the browser.


## User-goal workflows (Release 1.2.0)

A workflow profile is resolved by `GoalProfileService` and selects post-processing modules without creating separate crawl engines. Built-ins are `general`, `monitor`, `extract`, `audit` and `research`; multiple IDs can be combined. Custom profiles are JSON-only definitions under `data/profiles/` and are restricted to the known module names.

`CrawlCoordinator` archives successful HTML responses with `HtmlSnapshotStore` after parsing. The archive is keyed by SHA-256 of the requested normalized URL, updated on later runs, and bounded by an 80 MB output-directory budget and the configured per-response byte cap. Snapshot files are not executable and extraction/audit modules never issue a second fetch.

- `MonitoringService` compares full text fingerprints between runs; it can optionally select a CSS region from the archived HTML. It stores bounded text excerpts for review, preserves snapshots for URLs not visited in a partial run, applies keyword/minimum-change rules, and can send alert events to an explicitly configured HTTPS webhook.
- `DataExtractionService` runs local Jsoup CSS selectors against archived HTML, supports text/HTML/attribute values, bounded multi-match extraction, optional regex capture, required-field reporting and CSV/JSON output. User recipe files are local trusted configuration.
- `WebsiteAuditService` runs deterministic checks on title, description, H1, image alt attribute presence, canonical references, duplicate fingerprints and fetched internal 404/410 targets. It is not a full WCAG or SEO certification.
- `watch.sh` and `watch.bat` rerun the monitor profile at a configurable interval; they are local loop launchers, not a cloud scheduler.

The dashboard links to static reports for profiles, monitoring, extraction, audit and visual intelligence. The reports are generated at the end of a crawl; live API/SSE delivery is not included.
