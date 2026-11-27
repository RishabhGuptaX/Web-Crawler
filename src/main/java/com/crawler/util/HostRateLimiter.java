package com.crawler.util;

import java.net.URI;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** Combines a per-host concurrency cap with a minimum interval between request starts. */
public final class HostRateLimiter {
    private final ConcurrentHashMap<String, Object> locks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Long> nextAllowedNanos = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Semaphore> permits = new ConcurrentHashMap<>();

    /** Reserves one in-flight slot and waits until this host's next request time. */
    public Lease acquire(URI uri, Duration delay, int maxConcurrent) throws InterruptedException {
        String host = uri.getHost();
        if (host == null || host.isBlank()) throw new IllegalArgumentException("URI must have a hostname");
        String hostKey = host.toLowerCase(java.util.Locale.ROOT);
        Semaphore semaphore = permits.computeIfAbsent(hostKey, ignored -> new Semaphore(maxConcurrent, true));
        semaphore.acquire();
        boolean handedOff = false;
        try {
            Object lock = locks.computeIfAbsent(hostKey, ignored -> new Object());
            synchronized (lock) {
                long now = System.nanoTime();
                long target = Math.max(now, nextAllowedNanos.getOrDefault(hostKey, now));
                nextAllowedNanos.put(hostKey, target + Math.max(0, delay.toNanos()));
                long waitNanos = target - now;
                if (waitNanos > 0) TimeUnit.NANOSECONDS.sleep(waitNanos);
            }
            handedOff = true;
            return new Lease(semaphore);
        } finally {
            if (!handedOff) semaphore.release();
        }
    }

    public static final class Lease implements AutoCloseable {
        private final Semaphore semaphore;
        private final AtomicBoolean closed = new AtomicBoolean();

        private Lease(Semaphore semaphore) {
            this.semaphore = semaphore;
        }

        @Override
        public void close() {
            if (closed.compareAndSet(false, true)) semaphore.release();
        }
    }
}
