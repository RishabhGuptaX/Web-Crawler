package com.crawler.graph;

import com.crawler.model.CrawlEdge;
import com.crawler.model.PageResult;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.Set;

/** Builds a directed graph containing fetched pages and discovered-but-not-fetched targets. */
public final class CrawlGraph {
    private CrawlGraph() {}

    public static GraphData from(List<PageResult> pages, List<CrawlEdge> edges, int maxNodes) {
        if (maxNodes < 1) throw new IllegalArgumentException("maxNodes must be at least 1");
        Map<String, Node> nodes = new LinkedHashMap<>();
        for (PageResult page : pages) {
            if (nodes.size() >= maxNodes) break;
            nodes.put(page.url().toString(), new Node(page.url().toString(), page.title(), page.depth(), page.status().name()));
        }
        List<Edge> graphEdges = new ArrayList<>();
        Set<String> seenEdges = new LinkedHashSet<>();
        boolean truncated = pages.size() > maxNodes;
        for (CrawlEdge edge : edges) {
            if (graphEdges.size() >= maxNodes * 4) { truncated = true; break; }
            String source = edge.source().toString();
            String target = edge.target().toString();
            if (!nodes.containsKey(source)) continue;
            if (!nodes.containsKey(target)) {
                if (nodes.size() >= maxNodes) { truncated = true; continue; }
                Node parent = nodes.get(source);
                nodes.put(target, new Node(target, "Discovered — not fetched", parent.depth() + 1, "NOT_FETCHED"));
            }
            String edgeKey = source + "\u0000" + target;
            if (seenEdges.add(edgeKey)) graphEdges.add(new Edge(source, target));
        }
        return new GraphData(List.copyOf(nodes.values()), List.copyOf(graphEdges), truncated);
    }

    public record Node(String id, String title, int depth, String status) {}
    public record Edge(String source, String target) {}
    public record GraphData(List<Node> nodes, List<Edge> edges, boolean truncated) {}
}
