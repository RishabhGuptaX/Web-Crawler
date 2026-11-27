package com.crawler.frontier;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

/** FIFO frontier. The coordinator drains one complete depth layer at a time. */
public final class CrawlFrontier {
    private final Deque<UrlDepth> queue = new ArrayDeque<>();

    public synchronized void add(UrlDepth item) {
        queue.addLast(item);
    }

    public synchronized void addAll(Collection<UrlDepth> items) {
        items.forEach(queue::addLast);
    }

    public synchronized Optional<UrlDepth> poll() {
        return Optional.ofNullable(queue.pollFirst());
    }

    /** Drains only the contiguous head items at the requested depth. */
    public synchronized List<UrlDepth> drainDepth(int depth) {
        List<UrlDepth> layer = new ArrayList<>();
        while (!queue.isEmpty() && queue.peekFirst().depth() == depth) {
            layer.add(queue.removeFirst());
        }
        return List.copyOf(layer);
    }

    public synchronized int size() {
        return queue.size();
    }

    public synchronized boolean isEmpty() {
        return queue.isEmpty();
    }
}
