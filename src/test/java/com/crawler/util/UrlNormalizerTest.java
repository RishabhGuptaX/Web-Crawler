package com.crawler.util;

import org.junit.jupiter.api.Test;
import java.net.URI;
import static org.junit.jupiter.api.Assertions.*;

class UrlNormalizerTest {
    @Test void normalizesSchemeHostDefaultPortAndFragment() {
        assertEquals("https://example.com/a", UrlNormalizer.normalize("HTTPS://EXAMPLE.COM:443/a#section").toString());
    }
    @Test void preservesQueryExactly() {
        assertEquals("https://example.com/search?b=2&a=1", UrlNormalizer.normalize("https://example.com/search?b=2&a=1").toString());
    }
    @Test void resolvesRelativeLinks() {
        assertEquals(URI.create("https://example.com/docs/next"), UrlNormalizer.resolve(URI.create("https://example.com/docs/start"), "next"));
    }
    @Test void rejectsBadSchemesAndMalformedUrls() {
        assertThrows(IllegalArgumentException.class, () -> UrlNormalizer.normalize("javascript:alert(1)"));
        assertThrows(IllegalArgumentException.class, () -> UrlNormalizer.normalize("http://"));
    }
    @Test void removesDotSegments() {
        assertEquals("https://example.com/b", UrlNormalizer.normalize("https://example.com/a/../b").toString());
    }
    @Test void normalizesIpv6LiteralWithoutDoubleBrackets() {
        assertEquals("http://[::1]/a", UrlNormalizer.normalize("HTTP://[::1]:80/a#fragment").toString());
    }
    @Test void convertsInternationalizedHostnameToAscii() {
        assertEquals("https://xn--bcher-kva.de/", UrlNormalizer.normalize("https://bücher.de").toString());
    }
    @Test void rejectsOutOfRangePorts() {
        assertThrows(IllegalArgumentException.class, () -> UrlNormalizer.normalize("https://example.com:70000"));
    }
}
