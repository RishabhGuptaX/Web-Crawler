package com.crawler.storage;

import com.crawler.model.CrawlEdge;
import com.crawler.model.PageResult;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** In-memory repository for tests and runs where SQLite is disabled. */
public final class InMemoryCrawlRepository implements CrawlRepository {
    private final List<PageResult> pages = new CopyOnWriteArrayList<>();
    private final Set<CrawlEdge> edges = ConcurrentHashMap.newKeySet();

    @Override
    public void savePage(PageResult page) {
        pages.add(page);
    }

    @Override
    public void saveEdge(CrawlEdge edge) {
        edges.add(edge);
    }

    @Override
    public List<PageResult> pages() {
        return List.copyOf(pages);
    }

    @Override
    public List<CrawlEdge> edges() {
        return List.copyOf(edges);
    }

    @Override
    public void close() {
        // No external resources to release.
    }
}
