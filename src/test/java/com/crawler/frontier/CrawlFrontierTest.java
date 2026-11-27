package com.crawler.frontier;
import com.crawler.util.UrlNormalizer;import org.junit.jupiter.api.Test;import static org.junit.jupiter.api.Assertions.*;
class CrawlFrontierTest {@Test void fifoAndDepth(){var q=new CrawlFrontier();q.add(new UrlDepth(UrlNormalizer.normalize("https://e.com/a"),0));q.add(new UrlDepth(UrlNormalizer.normalize("https://e.com/b"),0));q.add(new UrlDepth(UrlNormalizer.normalize("https://e.com/c"),1));assertEquals(2,q.drainDepth(0).size());assertEquals("/c",q.poll().orElseThrow().url().getPath());}}
