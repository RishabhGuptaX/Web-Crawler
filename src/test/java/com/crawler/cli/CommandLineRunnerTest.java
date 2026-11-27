package com.crawler.cli;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CommandLineRunnerTest {
    @Test
    void parsesConfigurableCrawlAndBloomSettings() {
        var config = CommandLineRunner.parse(new String[]{
                "--seed", "https://example.com", "--threads", "4",
                "--per-host-concurrency", "2", "--bloom-capacity", "50000",
                "--bloom-fpp", "0.02", "--no-sqlite"});
        assertEquals(4, config.workerThreads());
        assertEquals(2, config.maxConcurrentPerHost());
        assertEquals(50_000, config.bloomExpectedInsertions());
        assertEquals(0.02, config.bloomFalsePositiveProbability());
        assertFalse(config.persistToSqlite());
    }

    @Test
    void rejectsUnknownAndConflictingOptions() {
        assertThrows(IllegalArgumentException.class,
                () -> CommandLineRunner.parse(new String[]{"--seed", "https://example.com", "--typo", "x"}));
        assertThrows(IllegalArgumentException.class,
                () -> CommandLineRunner.parse(new String[]{"--seed", "https://example.com", "--seeds", "https://other.com"}));
    }

    @Test
    void rejectsPerHostConcurrencyGreaterThanWorkerCount() {
        assertThrows(IllegalArgumentException.class,
                () -> CommandLineRunner.parse(new String[]{"--seed", "https://example.com", "--threads", "2", "--per-host-concurrency", "3"}));
    }
}
