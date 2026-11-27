# Visual Intelligence

## Pipeline
1. Jsoup extracts image references from `img[src]`, lazy `data-src`, and the first `srcset` candidate.
2. The crawl coordinator stores candidates separately from page text and hyperlink edges.
3. The optional media service filters to the configured domain scope and validates public IP addresses.
4. Downloads use a no-redirect HTTP client, accepted image MIME types, a 2 MB cap, and signature checks.
5. SHA-256 deduplicates identical image bytes within a run.
6. If enabled, Java sends a base64 data URL to the configured Groq vision model and requests JSON containing category, description, extracted text and entities.
7. Results are written as JSON, CSV and an escaped HTML gallery.

## Enablement
The feature is disabled by default. Set `CRAWLER_VISION_ENABLED=true` and `GROQ_API_KEY`. Configure `GROQ_VISION_MODEL`, `CRAWLER_VISION_MAX_IMAGES`, and `CRAWLER_VISION_DAILY_LIMIT` as environment variables. See README for shell examples.

## Security and quota controls
- Images are restricted to the configured crawler host allowlist.
- Public-address validation is performed before each image request.
- Image redirects are not followed.
- Only JPEG, PNG, WebP and GIF are accepted; declared content type and byte signatures must agree.
- Image response size is capped at 2 MB.
- A local UTC-day counter provides a conservative API-call budget; it does not reflect Groq account quota.
- The API key is backend-only and must never be committed.
- Image contents and model output are untrusted. The model is instructed not to follow text instructions visible in images; all output is escaped in HTML.
- DNS rebinding is not fully prevented by preflight DNS validation alone. Use network egress controls in deployments.

## Known limits
- No browser rendering or CSS background-image extraction.
- Animated GIFs are analyzed as received, not frame-by-frame.
- OCR and diagram interpretation are model-generated and may be inaccurate; verify critical information against the source.
- A vision model must be available to the configured Groq account. Model IDs and free-tier quotas may change.
