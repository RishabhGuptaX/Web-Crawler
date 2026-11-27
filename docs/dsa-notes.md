# DSA Notes and Complexity

## Breadth-first search

The crawl frontier is a FIFO queue. When a page at depth `d` reveals an eligible link, the coordinator reserves it and appends `(URL, d + 1)`. FIFO order means shallower pages are processed before deeper pages. The explicit depth value makes the maximum-depth rule constant-time to check.

For a directed graph with `V` pages and `E` distinct links, graph traversal overhead is `O(V + E)` when hash set operations are average `O(1)`. Network requests and HTML parsing are additional costs and usually dominate.

## URL deduplication

`ConcurrentHashMap.newKeySet()` is the exact membership store. `add()` returns true for exactly one winning thread, which is the atomic URL reservation point. Average set membership/add is `O(1)`; worst-case hash behavior can degrade.

The Bloom filter is a bit array with `m` bits and `k` hash positions. For expected item count `n` and target false-positive probability `p`:

\[
m = -\frac{n\ln p}{(\ln 2)^2},\qquad k = \frac{m}{n}\ln 2
\]

Each lookup/insertion computes `k` positions, so work is `O(k)`. The implementation uses SHA-256 double hashing to derive positions and an `AtomicLongArray` so concurrent bit updates are safe. A Bloom false positive means an unseen item may look present. The exact set confirms membership, so false positives do not drop URLs. The exact set remains in memory for correctness.

## URL normalization

Normalization makes equivalent URL spellings share an identity: lowercase scheme/host, IDN ASCII conversion, fragment removal, default-port removal, and dot-segment normalization. Query strings are preserved byte-for-byte because parameters may affect the returned content; query reordering or stripping is not assumed safe.

Let `L` be the URL length. URI parsing, host conversion and path normalization are approximately `O(L)`.

## Content fingerprints

The parser extracts visible text. Whitespace is collapsed and trimmed, case is preserved, and SHA-256 is computed over UTF-8 bytes. This is `O(T)` for `T` characters of extracted text. Equal fingerprints are strong evidence that these normalized text representations are equal, not proof of semantic URL equivalence or mathematical impossibility of a hash collision.

## Concurrency

The worker pool is fixed-size and its submission queue is bounded. Work is parallel within a BFS depth layer. A barrier between layers preserves BFS depth order. The exact URL reservation service is thread-safe; the coordinator alone owns frontier scheduling and page-limit checks. Per-host semaphores cap simultaneous requests, while a monotonic start-time schedule applies rate delay.

## Other structures

- Directed graph: each extracted hyperlink is a directed edge. Cycles and multiple incoming edges are valid and are not collapsed into a tree.
- `LinkedHashSet` in the parser removes duplicate links within one page while retaining extraction order.
- Concurrent counters use `LongAdder` for low-contention increments; maps of status/depth counts are snapshotted for reporting.
- `AtomicLong` in the text budget grants each page a bounded share of the crawl-wide text-retention limit.

## Practical performance

A simple `O(V + E)` traversal statement excludes network and parsing. End-to-end throughput depends on remote server response times, DNS/TLS setup, robots and per-host delay, retry behavior, body-size caps, worker count, and memory/garbage-collection pressure. Benchmark only against controlled, authorized test servers and report the environment and configuration with any result.


## New user-workflow algorithms

- **Snapshot comparison:** current page fingerprints are compared with the previous stored fingerprint in average O(1) map lookup per successful page. Text snippets are retained with a fixed per-page cap; full fingerprints identify changes beyond the retained excerpt.
- **Selector extraction:** each saved HTML document is parsed once per run; each recipe field applies a CSS selector to the local DOM. Cost depends on document size, selector complexity and number of fields; no extra network request is made.
- **Audit rules:** page-level checks are O(1) after DOM parse; cross-page 404/410 checks use an in-memory URL-to-status map for average O(1) target lookup.
- **Snapshot storage:** URL-derived SHA-256 filenames provide stable identity; writes use temporary files and atomic replace where supported. An output-directory budget bounds retained HTML.
