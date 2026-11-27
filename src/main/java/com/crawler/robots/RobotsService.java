package com.crawler.robots;

import com.crawler.util.HostRateLimiter;
import com.crawler.util.PublicAddressValidator;
import crawlercommons.robots.BaseRobotRules;
import crawlercommons.robots.SimpleRobotRulesParser;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** RFC 9309 parser wrapper. Network/5xx failures fail closed; 404 means no published rules. */
public final class RobotsService {
    private static final Logger log = LoggerFactory.getLogger(RobotsService.class);
    private static final int MAX_ROBOTS_BYTES = 512 * 1024;
    private final HttpClient client;
    private final Duration timeout;
    private final String userAgent;
    private final String productToken;
    private final HostRateLimiter limiter;
    private final Duration requestDelay;
    private final int maxConcurrentPerHost;
    private final boolean allowPrivateForLocalTests;
    private final ConcurrentHashMap<String, Policy> cache = new ConcurrentHashMap<>();

    public RobotsService(HttpClient client, Duration timeout, String userAgent, HostRateLimiter limiter,
                         Duration requestDelay, int maxConcurrentPerHost, boolean allowPrivateForLocalTests) {
        this.client = client;
        this.timeout = timeout;
        this.userAgent = userAgent;
        this.limiter = limiter;
        this.requestDelay = requestDelay;
        this.maxConcurrentPerHost = maxConcurrentPerHost;
        this.allowPrivateForLocalTests = allowPrivateForLocalTests;
        String token = userAgent.split("[/\\s(]", 2)[0].toLowerCase(Locale.ROOT);
        this.productToken = token.matches("[a-z_-][a-z0-9_-]*") ? token : "advancedwebcrawler";
    }

    public Policy policy(URI page) {
        String origin = page.getScheme() + "://" + page.getRawAuthority();
        return cache.computeIfAbsent(origin, key -> load(page));
    }

    private Policy load(URI page) {
        URI robots = URI.create(page.getScheme() + "://" + page.getRawAuthority() + "/robots.txt");
        try {
            PublicAddressValidator.validatePublic(robots, allowPrivateForLocalTests);
            try (HostRateLimiter.Lease ignored = limiter.acquire(robots, requestDelay, maxConcurrentPerHost)) {
                HttpRequest request = HttpRequest.newBuilder(robots).timeout(timeout)
                        .header("User-Agent", userAgent).GET().build();
                HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
                try (InputStream bodyStream = response.body()) {
                    int status = response.statusCode();
                    if (status == 404) return new Policy(null, true, 0, "robots.txt not found (allow)");
                    if (status >= 200 && status < 300) {
                        byte[] body = bodyStream.readNBytes(MAX_ROBOTS_BYTES + 1);
                        if (body.length > MAX_ROBOTS_BYTES) return new Policy(null, false, 0, "robots.txt exceeds 512 KB (deny)");
                        SimpleRobotRulesParser parser = new SimpleRobotRulesParser();
                        BaseRobotRules rules = parser.parseContent(robots.toString(), body,
                                response.headers().firstValue("Content-Type").orElse("text/plain"), List.of(productToken));
                        return new Policy(rules, false, Math.max(0, rules.getCrawlDelay()), "robots.txt loaded");
                    }
                    if (status >= 400 && status < 500)
                        return new Policy(null, false, 0, "robots.txt returned HTTP " + status + " (conservative deny)");
                    return new Policy(null, false, 0, "robots.txt unavailable: HTTP " + status + " (deny)");
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("Interrupted while retrieving robots.txt for {}", robots);
            return new Policy(null, false, 0, "robots.txt retrieval interrupted (conservative deny)");
        } catch (Exception e) {
            log.warn("Could not retrieve robots.txt for {}: {}", robots, e.toString());
            return new Policy(null, false, 0, "robots.txt retrieval failed (conservative deny)");
        }
    }

    public record Policy(BaseRobotRules rules, boolean allowAll, long crawlDelayMillis, String message) {
        public boolean allows(URI uri) { return allowAll || (rules != null && rules.isAllowed(uri.toASCIIString())); }
    }
}
