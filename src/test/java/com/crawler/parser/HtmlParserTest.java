package com.crawler.parser;

import org.junit.jupiter.api.Test;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import static org.junit.jupiter.api.Assertions.*;

class HtmlParserTest {
    @Test void extractsTitleTextAndResolvesBaseHref() throws Exception {
        String html = "<html><head><title>Docs</title><base href='/guide/'></head><body><a href='start'>Start</a><a href='mailto:a@b.com'>Email</a></body></html>";
        var parsed = new HtmlParser().parse(html.getBytes(StandardCharsets.UTF_8), "text/html; charset=utf-8", URI.create("https://example.com/index"), 1000);
        assertEquals("Docs", parsed.title());
        assertTrue(parsed.links().contains(URI.create("https://example.com/guide/start")));
        assertEquals(1, parsed.links().size());
    }

    @Test void discoversImageUrlsAndAltText() throws Exception {
        String html = "<html><body><img src='/assets/diagram.png' alt='System diagram'>"
                + "<img data-src='https://example.com/lazy.jpg' alt='Lazy image'>"
                + "<img src='data:image/png;base64,AAAA' alt='inline'></body></html>";
        var parsed = new HtmlParser().parse(html.getBytes(StandardCharsets.UTF_8), "text/html",
                URI.create("https://example.com/docs/page"), 1000);
        assertEquals(2, parsed.images().size());
        assertTrue(parsed.images().stream().anyMatch(i -> i.imageUrl().equals(URI.create("https://example.com/assets/diagram.png"))
                && i.altText().equals("System diagram")));
        assertTrue(parsed.images().stream().anyMatch(i -> i.imageUrl().equals(URI.create("https://example.com/lazy.jpg"))));
    }
}
