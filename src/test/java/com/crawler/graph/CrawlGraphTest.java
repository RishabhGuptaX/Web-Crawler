package com.crawler.graph;

import com.crawler.model.CrawlEdge;
import com.crawler.model.CrawlStatus;
import com.crawler.model.PageResult;
import org.junit.jupiter.api.Test;
import java.net.URI;
import java.time.Instant;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class CrawlGraphTest {
    @Test void representsCyclesAndDiscoveredTargetsWithoutPretendingTheyWereFetched() {
        URI a = URI.create("https://e.com/a"), b = URI.create("https://e.com/b"), c = URI.create("https://e.com/c");
        PageResult pa = page(a, 0), pb = page(b, 1);
        var graph = CrawlGraph.from(List.of(pa, pb), List.of(new CrawlEdge(a,b), new CrawlEdge(b,a), new CrawlEdge(b,c)), 10);
        assertEquals(3, graph.nodes().size());
        assertEquals(3, graph.edges().size());
        assertTrue(graph.nodes().stream().anyMatch(n -> n.id().equals(c.toString()) && n.status().equals("NOT_FETCHED")));
    }
    private PageResult page(URI url, int depth) {
        return new PageResult(url,url,depth,200,"text/html","title","text",List.of(),1,"f",false,CrawlStatus.SUCCESS,0,Instant.now(),null);
    }
}
