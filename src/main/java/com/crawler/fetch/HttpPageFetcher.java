package com.crawler.fetch;

import com.crawler.config.CrawlerConfig;
import com.crawler.robots.RobotsService;
import com.crawler.util.DomainScope;
import com.crawler.util.HostRateLimiter;
import com.crawler.util.PublicAddressValidator;
import com.crawler.util.UrlNormalizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/** Bounded HTTP fetcher with manual redirect validation, retry policy and per-host politeness. */
public final class HttpPageFetcher {
    private static final Logger log = LoggerFactory.getLogger(HttpPageFetcher.class);
    private static final Set<Integer> RETRY_STATUSES = Set.of(408, 425, 429, 500, 502, 503, 504);
    private static final long MAX_BACKOFF_MILLIS = 30_000;

    private final CrawlerConfig config;
    private final HttpClient client;
    private final RobotsService robots;
    private final HostRateLimiter limiter = new HostRateLimiter();
    private final DomainScope scope;

    public HttpPageFetcher(CrawlerConfig config, DomainScope scope) {
        this.config = config;
        this.scope = scope;
        this.client = HttpClient.newBuilder()
                .connectTimeout(config.requestTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        this.robots = new RobotsService(client, config.requestTimeout(), config.userAgent(), limiter,
                config.requestDelay(), config.maxConcurrentPerHost(),
                config.allowPrivateAddressesForLocalTests());
    }

    /** Fetches a bounded image without redirects, reusing the same domain, robots and host politeness controls. */
    public FetchResponse fetchMedia(URI imageUrl, int maxBytes) {
        long started = System.nanoTime();
        try {
            if (maxBytes < 1) throw new IllegalArgumentException("Image byte limit must be positive.");
            if (!scope.allows(imageUrl)) return failure(imageUrl, imageUrl, 0, null, 0, started,
                    "Image outside configured domain scope", true);
            PublicAddressValidator.validatePublic(imageUrl, config.allowPrivateAddressesForLocalTests());
            RobotsService.Policy policy = robots.policy(imageUrl);
            if (!policy.allows(imageUrl)) return failure(imageUrl, imageUrl, 0, null, 0, started,
                    "Image blocked by robots.txt", false);
            try (HostRateLimiter.Lease ignored = limiter.acquire(imageUrl,
                    effectiveDelay(policy.crawlDelayMillis()), config.maxConcurrentPerHost())) {
                HttpRequest request = HttpRequest.newBuilder(imageUrl).timeout(config.requestTimeout())
                        .header("User-Agent", config.userAgent())
                        .header("Accept", "image/jpeg,image/png,image/webp,image/gif")
                        .GET().build();
                HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
                try (InputStream body = response.body()) {
                    int status = response.statusCode();
                    String contentType = response.headers().firstValue("Content-Type").orElse(null);
                    if (status < 200 || status >= 300) return failure(imageUrl, imageUrl, status, contentType,
                            0, started, "Image HTTP status " + status, false);
                    long declared = response.headers().firstValueAsLong("Content-Length").orElse(-1);
                    if (declared > maxBytes) return failure(imageUrl, imageUrl, status, contentType,
                            0, started, "Image exceeds configured response limit", false);
                    byte[] bytes = body.readNBytes(maxBytes + 1);
                    if (bytes.length > maxBytes) return failure(imageUrl, imageUrl, status, contentType,
                            0, started, "Image exceeds configured response limit", false);
                    return new FetchResponse(imageUrl, imageUrl, status, contentType, bytes, 0,
                            elapsedMillis(started), null, false);
                }
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return failure(imageUrl, imageUrl, 0, null, 0, started, "Image fetch interrupted", false);
        } catch (Exception exception) {
            return failure(imageUrl, imageUrl, 0, null, 0, started,
                    exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage(),
                    exception instanceof SecurityException);
        }
    }

    public FetchResponse fetch(URI initialUrl) {
        long started = System.nanoTime();
        URI current = initialUrl;
        int retries = 0;
        Set<URI> visited = new HashSet<>();

        try {
            for (int redirect = 0; redirect <= config.maxRedirects(); redirect++) {
                if (!scope.allows(current)) {
                    return failure(initialUrl, current, 0, null, retries, started,
                            "URL outside configured domain scope", true);
                }
                if (!visited.add(current)) {
                    return failure(initialUrl, current, 0, null, retries, started,
                            "Redirect loop detected", false);
                }

                PublicAddressValidator.validatePublic(current, config.allowPrivateAddressesForLocalTests());
                RobotsService.Policy policy = robots.policy(current);
                if (Thread.currentThread().isInterrupted()) {
                    return failure(initialUrl, current, 0, null, retries, started, "Interrupted", false);
                }
                if (!policy.allows(current)) {
                    return failure(initialUrl, current, 0, null, retries, started,
                            "Blocked by robots.txt", false);
                }
                Duration delay = effectiveDelay(policy.crawlDelayMillis());
                int attempt = 0;
                boolean redirected = false;

                while (true) {
                    try (HostRateLimiter.Lease ignored = limiter.acquire(
                            current, delay, config.maxConcurrentPerHost())) {
                        HttpRequest request = HttpRequest.newBuilder(current)
                                .timeout(config.requestTimeout())
                                .header("User-Agent", config.userAgent())
                                .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.1")
                                .GET()
                                .build();
                        HttpResponse<InputStream> response = client.send(
                                request, HttpResponse.BodyHandlers.ofInputStream());
                        int status = response.statusCode();

                        if (isRedirect(status)) {
                            closeQuietly(response.body());
                            String location = response.headers().firstValue("Location").orElse(null);
                            if (location == null) {
                                return failure(initialUrl, current, status, null, retries, started,
                                        "Redirect response has no Location header", false);
                            }
                            if (redirect == config.maxRedirects()) {
                                return failure(initialUrl, current, status, null, retries, started,
                                        "Maximum redirects exceeded", false);
                            }
                            URI target = UrlNormalizer.resolve(current, location);
                            if (!scope.allows(target)) {
                                return failure(initialUrl, target, status, null, retries, started,
                                        "Redirect target is outside configured domain scope", true);
                            }
                            PublicAddressValidator.validatePublic(target, config.allowPrivateAddressesForLocalTests());
                            current = target;
                            redirected = true;
                            break;
                        }

                        if (RETRY_STATUSES.contains(status) && attempt < config.maxRetries()) {
                            closeQuietly(response.body());
                            retries++;
                            attempt++;
                            sleepBackoff(attempt, response.headers().firstValue("Retry-After").orElse(null));
                            continue;
                        }

                        String contentType = response.headers().firstValue("Content-Type").orElse("");
                        if (status < 200 || status >= 300) {
                            closeQuietly(response.body());
                            return failure(initialUrl, current, status, contentType, retries, started,
                                    "HTTP status " + status, false);
                        }
                        if (!isHtml(contentType)) {
                            closeQuietly(response.body());
                            return failure(initialUrl, current, status, contentType, retries, started,
                                    "Unsupported content type: " + contentType, false);
                        }

                        byte[] body;
                        try (InputStream input = response.body()) {
                            body = readBounded(input, config.maxResponseBytes());
                        } catch (ResponseTooLargeException exception) {
                            return failure(initialUrl, current, status, contentType, retries, started,
                                    exception.getMessage(), false);
                        }
                        return new FetchResponse(initialUrl, current, status, contentType,
                                body, retries, elapsedMillis(started), null, false);
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        return failure(initialUrl, current, 0, null, retries, started,
                                "Interrupted", false);
                    } catch (IOException exception) {
                        if (attempt < config.maxRetries()) {
                            retries++;
                            attempt++;
                            sleepBackoff(attempt, null);
                        } else {
                            return failure(initialUrl, current, 0, null, retries, started,
                                    "Network error: " + safeMessage(exception), false);
                        }
                    }
                }

                if (!redirected) {
                    return failure(initialUrl, current, 0, null, retries, started,
                            "Request ended without a response", false);
                }
                // Re-enter the outer loop to validate scope, address and robots for the redirect target.
            }
            return failure(initialUrl, current, 0, null, retries, started,
                    "Redirect handling ended unexpectedly", false);
        } catch (SecurityException | UnknownHostException exception) {
            return failure(initialUrl, current, 0, null, retries, started,
                    "Security validation failed: " + safeMessage(exception), true);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return failure(initialUrl, current, 0, null, retries, started, "Interrupted", false);
        } catch (Exception exception) {
            return failure(initialUrl, current, 0, null, retries, started,
                    safeMessage(exception), false);
        }
    }

    private Duration effectiveDelay(long robotsDelayMillis) {
        Duration robotsDelay = Duration.ofMillis(Math.max(0, robotsDelayMillis));
        return config.requestDelay().compareTo(robotsDelay) >= 0 ? config.requestDelay() : robotsDelay;
    }

    private static boolean isRedirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    private static boolean isHtml(String contentType) {
        String value = contentType.toLowerCase(Locale.ROOT);
        return value.contains("text/html") || value.contains("application/xhtml+xml");
    }

    private static byte[] readBounded(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream(Math.min(limit, 32_768));
        byte[] buffer = new byte[8192];
        int read;
        int total = 0;
        while ((read = input.read(buffer)) != -1) {
            total += read;
            if (total > limit) {
                throw new ResponseTooLargeException(
                        "Response exceeded configured maximum of " + limit + " bytes");
            }
            output.write(buffer, 0, read);
        }
        return output.toByteArray();
    }

    private void sleepBackoff(int attempt, String retryAfter) throws InterruptedException {
        long base = retryAfterMillis(retryAfter);
        if (base < 0) {
            base = Math.min(MAX_BACKOFF_MILLIS, 500L * (1L << Math.min(attempt - 1, 6)));
        }
        base = Math.min(MAX_BACKOFF_MILLIS, base);
        long jitter = ThreadLocalRandom.current().nextLong(Math.max(1, base / 2 + 1));
        Thread.sleep(Math.min(MAX_BACKOFF_MILLIS, base / 2 + jitter));
    }

    private static long retryAfterMillis(String value) {
        if (value == null || value.isBlank()) return -1;
        try {
            return Math.max(0, Math.multiplyExact(Long.parseLong(value.trim()), 1000L));
        } catch (Exception ignored) {
            try {
                return Math.max(0, Duration.between(Instant.now(),
                        ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant()).toMillis());
            } catch (Exception invalidDate) {
                return -1;
            }
        }
    }

    private FetchResponse failure(URI requested, URI finalUrl, int status, String contentType,
                                  int retries, long started, String error, boolean securityBlocked) {
        log.debug("Fetch failed for {}: {}", requested, error);
        return new FetchResponse(requested, finalUrl, status, contentType, null,
                retries, elapsedMillis(started), error, securityBlocked);
    }

    private static void closeQuietly(InputStream input) {
        try {
            input.close();
        } catch (IOException ignored) {
            // The response is already being discarded; there is no useful recovery path.
        }
    }

    private static long elapsedMillis(long started) {
        return (System.nanoTime() - started) / 1_000_000;
    }

    private static String safeMessage(Exception exception) {
        return exception.getMessage() == null
                ? exception.getClass().getSimpleName() : exception.getMessage();
    }

    private static final class ResponseTooLargeException extends IOException {
        private static final long serialVersionUID = 1L;

        private ResponseTooLargeException(String message) {
            super(message);
        }
    }
}
