package com.crawler.dedup;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.atomic.AtomicLongArray;

/**
 * Thread-safe Bloom filter backed by atomic 64-bit words. SHA-256 supplies
 * two independent-looking hashes; double hashing derives the k bit positions.
 */
public final class BloomFilter {
    private final AtomicLongArray words;
    private final long bitSize;
    private final int hashCount;

    public BloomFilter(long expectedInsertions, double falsePositiveProbability) {
        if (expectedInsertions < 1 || expectedInsertions > 50_000_000
                || !(falsePositiveProbability >= 0.000001 && falsePositiveProbability <= 0.5)) {
            throw new IllegalArgumentException(
                    "Bloom capacity must be 1–50,000,000 and false-positive probability 0.000001–0.5.");
        }

        // m = -n ln(p) / (ln 2)^2; k = (m/n) ln 2.
        long requestedBits = (long) Math.ceil(
                -expectedInsertions * Math.log(falsePositiveProbability) / (Math.log(2) * Math.log(2)));
        this.bitSize = Math.max(64, requestedBits);
        this.words = new AtomicLongArray(Math.toIntExact((bitSize + 63) / 64));
        this.hashCount = Math.max(1, (int) Math.round((double) bitSize / expectedInsertions * Math.log(2)));
    }

    public void add(String value) {
        long[] hashes = hashes(value);
        for (int i = 0; i < hashCount; i++) {
            long bit = bitIndex(hashes[0] + i * hashes[1]);
            int wordIndex = (int) (bit >>> 6);
            long mask = 1L << (bit & 63);
            words.getAndUpdate(wordIndex, oldValue -> oldValue | mask);
        }
    }

    public boolean mightContain(String value) {
        long[] hashes = hashes(value);
        for (int i = 0; i < hashCount; i++) {
            long bit = bitIndex(hashes[0] + i * hashes[1]);
            int wordIndex = (int) (bit >>> 6);
            long mask = 1L << (bit & 63);
            if ((words.get(wordIndex) & mask) == 0) {
                return false;
            }
        }
        return true;
    }

    private long bitIndex(long hash) {
        return Math.floorMod(hash, bitSize);
    }

    private static long[] hashes(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            ByteBuffer buffer = ByteBuffer.wrap(digest);
            long first = buffer.getLong();
            long second = buffer.getLong() | 1L; // odd step avoids a zero/even stride
            return new long[]{first, second};
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required by the Java runtime", exception);
        }
    }

    public long bitSize() {
        return bitSize;
    }

    public int hashCount() {
        return hashCount;
    }

    public int memoryBytes() {
        return words.length() * Long.BYTES;
    }
}
