# Interview Questions and Answers

## 1. Why did you choose BFS instead of DFS?
BFS explores pages in increasing link depth. A maximum depth therefore has a clear meaning, and the user can expect shallow pages to be considered before deeper pages. DFS could reach a very deep branch before exploring other links at the same shallow depth.

## 2. Why is depth stored with each URL?
The crawler does not need to reconstruct parent paths to know a page's depth. A `(URI, depth)` frontier item makes the depth check constant-time and helps enforce the layer barrier.

## 3. How is BFS preserved with multiple worker threads?
The coordinator drains one entire depth layer, fetches that layer in bounded concurrent chunks, and waits for all submitted work before scheduling links for the next layer. Pages at the same depth may finish in a different order, but a deeper page cannot start while a shallower layer remains in flight.

## 4. Why not use a normal unbounded executor queue?
An unbounded queue can accumulate a large frontier and create memory pressure. A fixed worker pool, bounded executor queue, chunked submissions, and page limit keep task growth controlled.

## 5. What problem does exact URL deduplication solve?
It prevents repeated requests and cycles from scheduling the same normalized URL more than once. The exact concurrent set is the authority; `add()` is the atomic reservation operation.

## 6. Why add a Bloom filter if a HashSet already exists?
A Bloom filter is a compact probabilistic pre-check. A negative result can skip a separate exact membership lookup, while a positive result is checked against the exact store. The exact set is still needed to guarantee correctness, so the Bloom filter does not replace it.

## 7. What is a Bloom-filter false positive?
An item never inserted may have all its `k` bits set by other items, so the filter says “possibly present.” It never intentionally returns a false negative if updates are correct. Here, an exact check prevents false positives from causing URLs to be discarded.

## 8. How do you choose Bloom-filter size and hash count?
For expected inserts `n` and false-positive probability `p`, use `m = -n ln(p)/(ln 2)^2` bits and `k = (m/n) ln 2` hash positions. Smaller `p` requires more memory and/or hash work.

## 9. Why normalize URLs before deduplicating?
Fragments, hostname case, default ports, and dot segments can represent the same resource location. Normalizing first prevents those variations from becoming duplicate queue entries. Query strings are preserved because they may change the response.

## 10. Why not sort or remove query parameters?
Parameter order and duplicate parameter keys can matter to applications and servers. Treating reordered queries as equal could incorrectly merge distinct pages.

## 11. How is duplicate content different from duplicate URLs?
URL deduplication compares canonical URL identities. Content deduplication hashes extracted visible text. Different URLs may serve the same normalized text, while one URL may return different content over time.

## 12. Why SHA-256?
It provides a stable, widely available cryptographic digest. It is used as a compact content fingerprint, not as proof that two URLs are semantically equivalent.

## 13. How do you prevent a redirect from escaping the allowed scope?
Automatic redirects are disabled. Each target is normalized and checked against the host allowlist, resolved-address policy and robots rules before a follow-up request is made.

## 14. How does the crawler reduce SSRF risk?
It accepts only HTTP(S), rejects user-info, blocks local hostnames and private/special IP ranges, checks every redirect, enforces a domain allowlist, and caps response sizes. DNS rebinding remains a limitation because the JDK client performs its own DNS resolution; network egress restrictions are needed for stronger protection.

## 15. What happens if `robots.txt` cannot be fetched?
The implementation fails closed for network errors, redirect responses, oversized files, 5xx, and non-404 4xx responses. A 404 is treated as no published robots policy. This is a deliberate conservative policy, not an attempt to bypass site rules.

## 16. How is politeness enforced with concurrent workers?
A shared per-host limiter combines a fair semaphore (maximum simultaneous requests) with a monotonic start-time schedule (minimum spacing between request starts). Robots crawl-delay can increase the configured delay.

## 17. Which failures are retried?
I/O failures and selected transient statuses (408, 425, 429, 500, 502, 503, 504) are retried a bounded number of times with exponential backoff and jitter. Permanent 4xx responses such as 404 are not retried.

## 18. How do you limit memory usage?
HTTP responses are read through a byte cap. Extracted text has a per-page limit and a run-wide atomic retention budget. The graph has a node/edge cap, and the worker executor queue is bounded.

## 19. Why is the dashboard described as static?
It is generated once after the crawl ends. It does not use polling, WebSockets, SSE or another live data channel, so it is accurately labelled an end-of-crawl snapshot.

## 20. What is persisted in SQLite, and can a crawl resume after a crash?
Page metadata/text and unique directed edges are persisted with URL and source-target constraints. The BFS queue and in-flight task state are not checkpointed; safe crash resume is a future enhancement rather than a current claim.

## 21. What is the graph complexity?
For `V` discovered pages and `E` distinct links, traversal and edge construction are `O(V + E)` with average constant-time hash operations. The UI limits the graph size to keep rendering usable.

## 22. What dominates real crawler performance?
Network latency, DNS/TLS, server response times, politeness intervals, retries, response sizes, parsing and memory pressure usually dominate the local queue/set operations.

## 23. What would you improve next?
A run-history schema and crash-safe resume design, sitemap discovery, richer text indexing, controlled benchmarks, and optionally a REST job API. Distributed crawling should wait until the single-machine scheduler is measured and proven correct.


## User-focused workflow additions

1. How do goal profiles avoid code duplication? They select post-processing modules over one shared crawler engine; configuration and crawl safety rules remain centralized.
2. How does Watchtower avoid treating a smaller crawl as page deletion? It preserves snapshots for URLs not visited in the current run and only compares pages that were fetched successfully.
3. Why archive HTML locally for extraction? CSS selectors need DOM structure; using the already fetched response avoids a second network call and keeps extraction reproducible.
4. How do you protect CSV exports? Quote fields, double embedded quotes, normalize multiline values and prefix formula-leading characters.
5. What can the website audit not prove? It cannot establish full SEO or WCAG conformance; some findings require context and manual review.
6. Why is the monitor webhook HTTPS-only? It carries page-change metadata to a user-configured endpoint and should not send data over plaintext transport; public-address validation reduces server-side request forgery risk.
