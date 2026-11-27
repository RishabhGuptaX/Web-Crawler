package com.crawler.frontier;

import java.net.URI;

/** Queue item used by breadth-first scheduling. */
public record UrlDepth(URI url, int depth) {
    public UrlDepth {
        if (url == null) throw new IllegalArgumentException("URL is required.");
        if (depth < 0) throw new IllegalArgumentException("Depth cannot be negative.");
    }
}
