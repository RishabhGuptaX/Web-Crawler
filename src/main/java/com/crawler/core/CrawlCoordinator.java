package com.crawler.core;

import com.crawler.config.ConfigValidator;
import com.crawler.config.CrawlerConfig;
import com.crawler.dedup.DeduplicationService;
import com.crawler.fetch.FetchResponse;
import com.crawler.fetch.HttpPageFetcher;
import com.crawler.frontier.CrawlFrontier;
import com.crawler.frontier.UrlDepth;
import com.crawler.metrics.CrawlMetrics;
import com.crawler.model.CrawlEdge;
import com.crawler.media.MediaCandidate;
import com.crawler.model.CrawlStatus;
import com.crawler.model.PageResult;
import com.crawler.parser.HtmlParser;
import com.crawler.storage.CrawlRepository;
import com.crawler.util.DomainScope;
import com.crawler.util.HtmlSnapshotStore;
import com.crawler.util.PublicAddressValidator;
import com.crawler.util.TextRetentionBudget;
import com.crawler.util.UrlNormalizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Owns scheduling and the breadth-first depth barrier. Pages in one depth layer
 * can be fetched concurrently, but no page in the next layer starts early.
 */
public final class CrawlCoordinator {
    private static final Logger log = LoggerFactory.getLogger(CrawlCoordinator.class);

    private final CrawlerConfig config;
    private final CrawlFrontier frontier = new CrawlFrontier();
    private final DeduplicationService deduplication;
    private final CrawlMetrics metrics = new CrawlMetrics();
    private final HtmlParser parser = new HtmlParser();
    private final TextRetentionBudget textRetentionBudget;
    private final CrawlRepository repository;
    private final DomainScope domainScope;
    private final HttpPageFetcher fetcher;
    private final HtmlSnapshotStore htmlSnapshotStore;
    private final ExecutorService workers;
    private final Map<String, URI> fingerprintOwners = new HashMap<>();
    private final Set<String> discoveredUrls = new HashSet<>();
    private final Set<CrawlEdge> edges = ConcurrentHashMap.newKeySet();
    private final Set<MediaCandidate> mediaCandidates = ConcurrentHashMap.newKeySet();
    private final CountDownLatch crawlFinished = new CountDownLatch(1);
    private volatile boolean cancelled;

    public CrawlCoordinator(CrawlerConfig config, CrawlRepository repository) {
        this.config = ConfigValidator.validate(config);
        this.repository = repository;
        this.domainScope = new DomainScope(this.config.allowedHosts(), this.config.includeSubdomains());
        this.deduplication = new DeduplicationService(
                this.config.bloomExpectedInsertions(), this.config.bloomFalsePositiveProbability());
        this.textRetentionBudget = new TextRetentionBudget(this.config.maxTotalTextChars());
        this.fetcher = new HttpPageFetcher(this.config, domainScope);
        this.htmlSnapshotStore = new HtmlSnapshotStore(this.config.outputDirectory(), 80L * 1024 * 1024, this.config.maxResponseBytes());

        AtomicInteger threadNumber = new AtomicInteger();
        this.workers = new ThreadPoolExecutor(
                this.config.workerThreads(),
                this.config.workerThreads(),
                0L,
                TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(Math.max(1, this.config.workerThreads() * 2)),
                task -> {
                    Thread thread = new Thread(task, "crawler-worker-" + threadNumber.incrementAndGet());
                    thread.setDaemon(false);
                    return thread;
                },
                new ThreadPoolExecutor.CallerRunsPolicy());
    }

    public List<PageResult> crawl() {
        metrics.start();
        List<PageResult> runPages = new ArrayList<>();
        try {
            scheduleSeeds();
            int depth = 0;
            while (!frontier.isEmpty() && depth <= config.maxDepth() && !cancelled) {
                List<UrlDepth> layer = frontier.drainDepth(depth);
                metrics.queued(frontier.size());
                if (layer.isEmpty()) {
                    depth++;
                    continue;
                }

                log.info("Processing BFS depth {}: {} URL(s), {} worker(s)",
                        depth, layer.size(), config.workerThreads());
                List<FetchWork> completed = processLayer(layer);
                List<UrlDepth> nextLayer = new ArrayList<>();

                // This coordinator thread is the only component that schedules links.
                for (FetchWork work : completed) {
                    PageResult page = toPageResult(work);
                    runPages.add(page);
                    List<CrawlEdge> pageEdges = page.outgoingLinks().stream()
                            .map(link -> new CrawlEdge(page.url(), link)).toList();
                    repository.savePageAndEdges(page, pageEdges);
                    updateMetrics(page);
                    recordOutgoingLinks(page, work.parsed, nextLayer);
                }

                frontier.addAll(nextLayer);
                metrics.queued(frontier.size());
                log.info("Depth {} complete: processed={}, next-depth queue={}, total scheduled={}",
                        depth, completed.size(), nextLayer.size(), deduplication.uniqueCount());
                depth++;
            }
            return List.copyOf(runPages);
        } finally {
            stopWorkers();
            crawlFinished.countDown();
        }
    }

    private void scheduleSeeds() {
        for (String seed : config.seedUrls()) {
            URI url = UrlNormalizer.normalize(seed);
            try {
                PublicAddressValidator.validatePublic(url, config.allowPrivateAddressesForLocalTests());
            } catch (Exception exception) {
                throw new IllegalArgumentException(
                        "Seed URL failed public-address validation: " + url + " (" + exception.getMessage() + ")",
                        exception);
            }
            if (!domainScope.allows(url)) {
                throw new IllegalArgumentException("Seed URL is outside the configured domain scope: " + url);
            }
            recordDiscovered(url);
            if (deduplication.uniqueCount() >= config.maxPages()) {
                break;
            }
            if (deduplication.reserve(url)) {
                frontier.add(new UrlDepth(url, 0));
                metrics.scheduled();
            }
        }
        metrics.queued(frontier.size());
    }

    private void recordOutgoingLinks(PageResult page, HtmlParser.ParsedPage parsed, List<UrlDepth> nextLayer) {
        if (!page.successful() || parsed == null) {
            return;
        }
        for (URI link : parsed.links()) {
            if (!domainScope.allows(link)) {
                continue;
            }
            recordDiscovered(link);
            CrawlEdge edge = new CrawlEdge(page.url(), link);
            edges.add(edge);
            if (page.depth() >= config.maxDepth()) {
                continue;
            }
            if (deduplication.contains(link)) {
                metrics.duplicateUrl();
                continue;
            }
            if (deduplication.uniqueCount() >= config.maxPages()) {
                continue;
            }
            if (deduplication.reserve(link)) {
                nextLayer.add(new UrlDepth(link, page.depth() + 1));
                metrics.scheduled();
            } else {
                metrics.duplicateUrl();
            }
        }
    }

    private void recordDiscovered(URI url) {
        if (discoveredUrls.add(url.toASCIIString())) {
            metrics.discovered(1);
        }
    }

    private List<FetchWork> processLayer(List<UrlDepth> layer) {
        List<FetchWork> results = new ArrayList<>(layer.size());
        int chunkSize = Math.max(1, config.workerThreads() * 2);

        for (int start = 0; start < layer.size() && !cancelled; start += chunkSize) {
            List<UrlDepth> chunk = layer.subList(start, Math.min(layer.size(), start + chunkSize));
            CompletionService<FetchWork> completion = new ExecutorCompletionService<>(workers);
            List<Future<FetchWork>> submitted = new ArrayList<>(chunk.size());
            for (UrlDepth item : chunk) {
                submitted.add(completion.submit(() -> fetchOne(item)));
            }

            boolean interrupted = false;
            for (int received = 0; received < submitted.size();) {
                try {
                    results.add(completion.take().get());
                    received++;
                } catch (InterruptedException exception) {
                    // Drain the current layer's submitted tasks before restoring interruption.
                    interrupted = true;
                    cancelled = true;
                } catch (ExecutionException exception) {
                    received++;
                    log.error("Crawler worker failed unexpectedly", exception.getCause());
                }
            }
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
        return results;
    }

    private FetchWork fetchOne(UrlDepth item) {
        metrics.inFlightDelta(1);
        FetchResponse response;
        try {
            response = fetcher.fetch(item.url());
        } finally {
            metrics.inFlightDelta(-1);
        }

        HtmlParser.ParsedPage parsed = null;
        String error = response.error();
        if (response.ok()) {
            try {
                parsed = parser.parse(response.body(), response.contentType(),
                        response.finalUrl(), config.maxTextChars());
                parsed = new HtmlParser.ParsedPage(parsed.title(),
                        textRetentionBudget.retain(parsed.text()), parsed.links(), parsed.images(), parsed.contentFingerprint());
                mediaCandidates.addAll(parsed.images());
                if (response.contentType() != null && (response.contentType().toLowerCase(java.util.Locale.ROOT).contains("text/html")
                        || response.contentType().toLowerCase(java.util.Locale.ROOT).contains("application/xhtml+xml"))) {
                    try {
                        boolean archived = htmlSnapshotStore.save(item.url(), response.body());
                        if (!archived) log.debug("HTML snapshot not archived due to retention limits: {}", item.url());
                    } catch (Exception archiveError) {
                        log.warn("Could not archive HTML snapshot for {}: {}", item.url(), archiveError.getMessage());
                    }
                }
            } catch (Exception exception) {
                error = "HTML parsing failed: " + exception.getMessage();
            }
        }
        return new FetchWork(item, response, parsed, error);
    }

    private PageResult toPageResult(FetchWork work) {
        FetchResponse response = work.response();
        CrawlStatus status;
        String title = "";
        String text = "";
        String fingerprint = null;
        boolean duplicateContent = false;
        List<URI> outgoingLinks = List.of();

        if (response.securityBlocked()) {
            status = CrawlStatus.SECURITY_BLOCKED;
        } else if (work.error() != null && work.error().contains("robots.txt")) {
            status = CrawlStatus.ROBOTS_BLOCKED;
        } else if (work.error() != null && work.error().startsWith("Unsupported content type")) {
            status = CrawlStatus.UNSUPPORTED_CONTENT;
        } else if (response.statusCode() >= 400) {
            status = CrawlStatus.HTTP_ERROR;
        } else if (response.ok() && work.parsed() != null) {
            status = CrawlStatus.SUCCESS;
            title = work.parsed().title();
            text = work.parsed().text();
            outgoingLinks = work.parsed().links().stream().filter(domainScope::allows).toList();
            fingerprint = work.parsed().contentFingerprint();
            duplicateContent = fingerprintOwners.putIfAbsent(fingerprint, work.item().url()) != null;
        } else {
            status = CrawlStatus.FETCH_ERROR;
        }

        return new PageResult(work.item().url(), response.finalUrl(), work.item().depth(),
                response.statusCode(), response.contentType(), title, text, outgoingLinks,
                response.durationMillis(), fingerprint, duplicateContent, status,
                response.retries(), Instant.now(), work.error());
    }

    private void updateMetrics(PageResult page) {
        metrics.page(page.statusCode(), page.depth(), page.fetchDurationMillis(), page.successful());
        for (int retry = 0; retry < page.retryCount(); retry++) {
            metrics.retry();
        }
        if (page.status() == CrawlStatus.ROBOTS_BLOCKED) {
            metrics.robotsBlocked();
        }
        if (page.duplicateContent()) {
            metrics.duplicateContent();
        }
    }

    private void stopWorkers() {
        workers.shutdown();
        try {
            if (!workers.awaitTermination(30, TimeUnit.SECONDS)) {
                workers.shutdownNow();
                if (!workers.awaitTermination(5, TimeUnit.SECONDS)) {
                    log.warn("Some crawler workers did not terminate after shutdown");
                }
            }
        } catch (InterruptedException exception) {
            workers.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    /** Requests cancellation after the currently submitted depth layer drains. */
    public void cancel() {
        cancelled = true;
    }

    /** Used by the JVM shutdown hook to allow the active layer to drain before exit. */
    public void cancelAndAwait(Duration timeout) {
        cancel();
        try {
            if (!crawlFinished.await(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                workers.shutdownNow();
            }
        } catch (InterruptedException exception) {
            workers.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    public CrawlMetrics metrics() {
        return metrics;
    }

    public DeduplicationService deduplication() {
        return deduplication;
    }

    public List<CrawlEdge> edges() {
        return List.copyOf(edges);
    }

    public List<MediaCandidate> mediaCandidates() {
        return List.copyOf(mediaCandidates);
    }

    public HttpPageFetcher mediaFetcher() {
        return fetcher;
    }

    public int queuedCount() {
        return frontier.size();
    }

    private record FetchWork(UrlDepth item, FetchResponse response,
                             HtmlParser.ParsedPage parsed, String error) { }
}
