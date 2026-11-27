package com.crawler.dedup;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BloomFilterTest {
    @Test void insertedValuesAlwaysRemainPossibleMembers() {
        BloomFilter filter = new BloomFilter(1000, 0.01);
        for (int i = 0; i < 1000; i++) filter.add("url-" + i);
        for (int i = 0; i < 1000; i++) assertTrue(filter.mightContain("url-" + i));
        assertTrue(filter.memoryBytes() > 0);
        assertTrue(filter.hashCount() > 0);
    }
}
