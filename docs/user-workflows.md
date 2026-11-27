# User-focused workflows (Release 1.2.0)

The original BFS crawler remains the shared engine. Goal profiles select optional post-processing modules; they do not create separate crawler implementations.

## List workflows

```bash
mvn exec:java -Dexec.args="--list-profiles"
```

Built-ins:

- `general` — standard crawl, reports and visual-intelligence placeholder.
- `monitor` — compares successful page snapshots across runs.
- `extract` — applies CSS selector recipes to locally archived HTML.
- `audit` — checks common page metadata, headings, image alt attributes, duplicate fingerprints and crawled internal 404/410 links.
- `research` — uses the crawler's text, keyword and visual outputs as a source-collection workflow.

Profiles can be combined:

```bash
mvn exec:java -Dexec.args="--seed https://your-authorized-site.example --depth 2 --max-pages 80 --profile monitor,extract,audit --recipe examples/extraction-recipes/internship-listings.json"
```

## 1. Goal profiles

A user profile is JSON in `data/profiles/<id>.json`:

```json
{
  "id": "job-watch",
  "label": "Job opening watch",
  "description": "Compare public career pages and extract job fields.",
  "modules": ["monitor", "extract"]
}
```

Allowed modules are `monitor`, `extract`, `audit`, and `research`. Example profiles are in `examples/profiles/`. Copy one to `data/profiles/` and use `--profile job-watch`. `reports/profiles.html` lists the built-in and user-defined profiles. Profiles describe processing workflows; crawl depth, URL scope, timeouts and request limits remain explicit CLI/wizard settings.

## 2. Website Watchtower

Each successful page's normalized-text fingerprint is compared with the previous snapshot. Snapshots are stored in `data/monitoring/page-snapshots.json`; this state is shared across runs and is not deleted when a URL is absent from a smaller/failed crawl. The first monitoring run creates a baseline and does not send alerts. Later new URLs and content changes can match `data/monitoring-rules.json`.

Copy `data/monitoring-rules.example.json` to `data/monitoring-rules.json`, then edit:

- `selector`: optional CSS selector that narrows the monitored content to a section such as `main .job-listings`; blank means the full extracted page text.
- `includeKeywords`: at least one must match the selected page text; empty means any content.
- `excludeKeywords`: any matching term suppresses the alert.
- `minimumChangedCharacters`: minimum changed-character estimate for content-change alerts.
- `alertOnNewPages`: allow new URLs to trigger an alert after the initial baseline.

Run a later crawl with the same profile and output/state directories to compare versions:

```bash
mvn exec:java -Dexec.args="--seed https://your-authorized-site.example/careers --depth 2 --max-pages 60 --profile monitor"
```

Optional HTTPS webhook delivery uses `CRAWLER_ALERT_WEBHOOK_URL`. The endpoint must resolve to public addresses; redirects are not followed. Only alert events are sent, capped at 100 events per request. Configure a receiver you control and avoid placing credentials in URLs. Email/SMTP delivery is not included in this release.

For recurring checks, `watch.sh` (macOS/Linux) and `watch.bat` (Windows) repeat a monitoring crawl. The default interval is six hours. Set `CRAWLER_WATCH_INTERVAL_SECONDS` (minimum 60) and `CRAWLER_WATCH_PROFILE` to customize. The same `data/monitoring` snapshot store is reused. Stop with Ctrl+C.

## 3. Data Extraction Studio

HTML responses are archived locally under `reports/html-snapshots/` with SHA-256 URL-derived filenames. The archive is bounded to 80 MB per output directory and the per-response limit. Extraction reads these saved copies and does **not** make second HTTP requests.

Recipe example:

```json
{
  "name": "Internship listings",
  "description": "Extract public role details from a career page.",
  "fields": [
    { "name": "job_title", "selector": "h1, h2.job-title", "attribute": "text", "multiple": false, "required": true },
    { "name": "apply_url", "selector": "a.apply[href]", "attribute": "href", "multiple": false, "required": false }
  ]
}
```

Supported attributes are `text`, `html`, or a named HTML attribute such as `href`, `src`, `content` or `datetime`. `multiple=true` joins up to 25 matches using ` | `. An optional Java regular expression keeps group 1 (or the whole match when there is no capture group). Regexes are trusted local configuration; keep them simple and avoid catastrophic backtracking.

Run:

```bash
mvn exec:java -Dexec.args="--seed https://your-authorized-site.example/careers --depth 2 --max-pages 50 --profile extract --recipe examples/extraction-recipes/internship-listings.json"
```

Outputs: `extracted-data.csv`, `extracted-data.json` and `extraction-studio.html`. Missing required fields are listed in the exported records. The supplied recipes are examples; selectors must be adapted to the site's actual DOM.

## 4. Website Health Audit

```bash
mvn exec:java -Dexec.args="--seed https://your-authorized-site.example --depth 3 --max-pages 150 --profile audit"
```

The audit checks title, meta description, H1, images missing an `alt` attribute, canonical link presence, duplicate text fingerprints and internal 404/410 links where the target was fetched. Outputs are `website-audit.csv`, `website-audit.json` and `website-audit.html`.

This is a focused technical audit, not a complete SEO, WCAG or legal compliance certification. An empty `alt` can be valid for decorative images; human review is needed. Links to targets not fetched because of depth/page limits are not declared broken.

## Shared safety model

All page URLs still pass the original domain-scope, robots, rate-limit, redirect and public-address checks. Image and page analysis is optional. Do not crawl restricted, authenticated or disallowed areas. User-created selectors and regexes operate only on locally archived HTML, not executable scripts.
