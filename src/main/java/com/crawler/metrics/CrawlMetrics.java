package com.crawler.metrics;

import java.time.Duration;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;

/** Low-contention thread-safe counters and gauges for one crawl run. */
public final class CrawlMetrics {
    private final LongAdder discovered = new LongAdder();
    private final LongAdder scheduled = new LongAdder();
    private final LongAdder processed = new LongAdder();
    private final LongAdder successful = new LongAdder();
    private final LongAdder failed = new LongAdder();
    private final LongAdder duplicateUrls = new LongAdder();
    private final LongAdder duplicateContent = new LongAdder();
    private final LongAdder retries = new LongAdder();
    private final LongAdder robotsBlocked = new LongAdder();
    private final LongAdder responseMillis = new LongAdder();
    private final LongAdder fetchCount = new LongAdder();
    private final ConcurrentHashMap<Integer, LongAdder> statusCounts = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Integer, LongAdder> depthCounts = new ConcurrentHashMap<>();
    private final AtomicInteger queued = new AtomicInteger();
    private final AtomicInteger inFlight = new AtomicInteger();
    private volatile long startedNanos = System.nanoTime();

    public void start() { startedNanos = System.nanoTime(); }
    public void discovered(long count) { discovered.add(count); }
    public void scheduled() { scheduled.increment(); }
    public void duplicateUrl() { duplicateUrls.increment(); }
    public void duplicateContent() { duplicateContent.increment(); }
    public void retry() { retries.increment(); }
    public void robotsBlocked() { robotsBlocked.increment(); }

    public void queued(int count) {
        queued.set(Math.max(0, count));
    }

    public void inFlightDelta(int delta) {
        inFlight.updateAndGet(current -> Math.max(0, current + delta));
    }

    public int queued() { return queued.get(); }
    public int inFlight() { return inFlight.get(); }

    public void page(int statusCode, int depth, long durationMillis, boolean succeeded) {
        processed.increment();
        if (succeeded) successful.increment();
        else failed.increment();
        if (statusCode > 0) {
            statusCounts.computeIfAbsent(statusCode, ignored -> new LongAdder()).increment();
        }
        depthCounts.computeIfAbsent(depth, ignored -> new LongAdder()).increment();
        responseMillis.add(durationMillis);
        fetchCount.increment();
    }

    public long discovered() { return discovered.sum(); }
    public long scheduledCount() { return scheduled.sum(); }
    public long processedCount() { return processed.sum(); }
    public long successCount() { return successful.sum(); }
    public long failedCount() { return failed.sum(); }
    public long duplicateUrlCount() { return duplicateUrls.sum(); }
    public long duplicateContentCount() { return duplicateContent.sum(); }
    public long retryCount() { return retries.sum(); }
    public long robotsBlockedCount() { return robotsBlocked.sum(); }

    public long durationMillis() {
        return Duration.ofNanos(System.nanoTime() - startedNanos).toMillis();
    }

    public double avgFetchMillis() {
        return fetchCount.sum() == 0 ? 0 : (double) responseMillis.sum() / fetchCount.sum();
    }

    public double pagesPerSecond() {
        double seconds = durationMillis() / 1000.0;
        return seconds <= 0 ? 0 : processedCount() / seconds;
    }

    public Map<Integer, Long> statusCounts() { return snapshot(statusCounts); }
    public Map<Integer, Long> depthCounts() { return snapshot(depthCounts); }

    private static Map<Integer, Long> snapshot(Map<Integer, LongAdder> counters) {
        Map<Integer, Long> result = new TreeMap<>();
        counters.forEach((key, value) -> result.put(key, value.sum()));
        return Map.copyOf(result);
    }
}
