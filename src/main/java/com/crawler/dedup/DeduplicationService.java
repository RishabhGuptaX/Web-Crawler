package com.crawler.dedup;

import java.net.URI;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/** Exact URL store is authoritative; Bloom positives are always confirmed. */
public final class DeduplicationService {
    private final Set<String> exactUrls = ConcurrentHashMap.newKeySet();
    private final BloomFilter bloomFilter;
    private final LongAdder membershipChecks = new LongAdder();
    private final LongAdder uniqueReservations = new LongAdder();
    private final LongAdder duplicateReservations = new LongAdder();
    private final LongAdder bloomPositives = new LongAdder();
    private final LongAdder observedFalsePositives = new LongAdder();

    public DeduplicationService(long expectedInsertions, double falsePositiveProbability) {
        this.bloomFilter = new BloomFilter(expectedInsertions, falsePositiveProbability);
    }

    /**
     * Atomically reserves a normalized URL. The successful exact-set add is
     * the linearization point; Bloom membership never discards a URL alone.
     */
    public boolean reserve(URI normalizedUrl) {
        String key = normalizedUrl.toASCIIString();
        membershipChecks.increment();
        boolean bloomSaysMaybe = bloomFilter.mightContain(key);
        if (bloomSaysMaybe) {
            bloomPositives.increment();
        }

        if (exactUrls.contains(key)) {
            duplicateReservations.increment();
            return false;
        }

        if (exactUrls.add(key)) {
            bloomFilter.add(key);
            uniqueReservations.increment();
            if (bloomSaysMaybe) {
                observedFalsePositives.increment();
            }
            return true;
        }

        // Another thread won the race between contains() and add().
        duplicateReservations.increment();
        return false;
    }

    public boolean contains(URI normalizedUrl) {
        return exactUrls.contains(normalizedUrl.toASCIIString());
    }

    public long membershipChecks() { return membershipChecks.sum(); }
    public long uniqueCount() { return uniqueReservations.sum(); }
    public long duplicateCount() { return duplicateReservations.sum(); }
    public long bloomPositives() { return bloomPositives.sum(); }
    public long observedFalsePositives() { return observedFalsePositives.sum(); }
    public long bloomBits() { return bloomFilter.bitSize(); }
    public int bloomHashes() { return bloomFilter.hashCount(); }
    public int bloomMemoryBytes() { return bloomFilter.memoryBytes(); }
}
