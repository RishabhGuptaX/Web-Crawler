package com.crawler.storage;

import com.crawler.model.CrawlEdge;
import com.crawler.model.PageResult;

import java.util.List;

/** Persistence boundary for fetched page metadata and directed crawl edges. */
public interface CrawlRepository extends AutoCloseable {
    void savePage(PageResult page);
    void saveEdge(CrawlEdge edge);

    /**
     * Saves one page and its outgoing edges together where the implementation
     * supports transactions. The default keeps lightweight repositories simple.
     */
    default void savePageAndEdges(PageResult page, List<CrawlEdge> edges) {
        savePage(page);
        for (CrawlEdge edge : edges) saveEdge(edge);
    }

    List<PageResult> pages();
    List<CrawlEdge> edges();
    @Override void close();
}
