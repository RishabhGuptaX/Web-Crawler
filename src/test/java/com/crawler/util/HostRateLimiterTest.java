package com.crawler.util;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class HostRateLimiterTest {
    @Test
    void enforcesPerHostConcurrentRequestCapAcrossSchemesAndPorts() throws Exception {
        HostRateLimiter limiter = new HostRateLimiter();
        URI url = URI.create("https://example.com/a");
        HostRateLimiter.Lease first = limiter.acquire(url, Duration.ZERO, 1);
        CountDownLatch started = new CountDownLatch(1);
        AtomicBoolean acquired = new AtomicBoolean();
        Thread secondRequest = new Thread(() -> {
            started.countDown();
            try (HostRateLimiter.Lease ignored = limiter.acquire(URI.create("http://example.com:8080/other"), Duration.ZERO, 1)) {
                acquired.set(true);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        });
        secondRequest.start();
        assertTrue(started.await(1, TimeUnit.SECONDS));
        Thread.sleep(80);
        assertFalse(acquired.get());
        first.close();
        secondRequest.join(1_000);
        assertTrue(acquired.get());
    }
}
