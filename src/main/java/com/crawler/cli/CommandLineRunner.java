package com.crawler.cli;

import com.crawler.config.ConfigValidator;
import com.crawler.config.CrawlerConfig;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;

public final class CommandLineRunner {
    private CommandLineRunner() {}

    public static CrawlerConfig parse(String[] args) {
        Map<String, String> options = new HashMap<>();
        Set<String> flags = Set.of("--include-subdomains", "--no-sqlite");
        Set<String> valueOptions = Set.of("--seed", "--seeds", "--depth", "--max-pages", "--threads",
                "--per-host-concurrency", "--allow-domain", "--keyword", "--output", "--delay-ms", "--timeout-sec", "--retries",
                "--max-redirects", "--max-response-bytes", "--max-text-chars", "--max-total-text-chars", "--bloom-capacity",
                "--bloom-fpp", "--sqlite");
        for (int i = 0; i < args.length; i++) {
            String key = args[i];
            if (flags.contains(key)) {
                if (options.putIfAbsent(key, "true") != null) throw new IllegalArgumentException("Option repeated: " + key);
                continue;
            }
            if (!valueOptions.contains(key)) throw new IllegalArgumentException("Unknown option: " + key);
            if (i + 1 >= args.length || args[i + 1].startsWith("--")) throw new IllegalArgumentException("Missing value for " + key);
            if (options.putIfAbsent(key, args[++i]) != null) throw new IllegalArgumentException("Option repeated: " + key);
        }
        List<String> seeds = split(options.getOrDefault("--seeds", options.getOrDefault("--seed", "")));
        if (seeds.isEmpty()) throw new IllegalArgumentException("Provide --seed URL or --seeds URL1,URL2");
        if (options.containsKey("--seed") && options.containsKey("--seeds")) {
            throw new IllegalArgumentException("Use --seed or --seeds, not both.");
        }
        CrawlerConfig defaults = CrawlerConfig.defaults(seeds);
        Set<String> hosts = new HashSet<>(split(options.getOrDefault("--allow-domain", "")));
        int workerThreads = integer(options, "--threads", 4);
        CrawlerConfig config = new CrawlerConfig(seeds,
                integer(options, "--depth", 2), integer(options, "--max-pages", 100),
                workerThreads, integer(options, "--per-host-concurrency", Math.min(2, workerThreads)), hosts, options.containsKey("--include-subdomains"),
                options.getOrDefault("--keyword", ""), Path.of(options.getOrDefault("--output", "reports")),
                Duration.ofMillis(integer(options, "--delay-ms", 750)),
                Duration.ofSeconds(integer(options, "--timeout-sec", 12)),
                integer(options, "--retries", 2), integer(options, "--max-redirects", 5),
                integer(options, "--max-response-bytes", 2 * 1024 * 1024),
                integer(options, "--max-text-chars", 250_000),
                longInteger(options, "--max-total-text-chars", 10_000_000),
                longInteger(options, "--bloom-capacity", 250_000),
                decimal(options, "--bloom-fpp", 0.01),
                !options.containsKey("--no-sqlite"), Path.of(options.getOrDefault("--sqlite", "data/crawler.db")),
                defaults.userAgent(), false);
        return ConfigValidator.validate(config);
    }

    private static int integer(Map<String, String> options, String key, int defaultValue) {
        try { return Integer.parseInt(options.getOrDefault(key, String.valueOf(defaultValue))); }
        catch (NumberFormatException e) { throw new IllegalArgumentException(key + " must be an integer"); }
    }

    private static long longInteger(Map<String, String> options, String key, long defaultValue) {
        try { return Long.parseLong(options.getOrDefault(key, String.valueOf(defaultValue))); }
        catch (NumberFormatException e) { throw new IllegalArgumentException(key + " must be an integer"); }
    }

    private static double decimal(Map<String, String> options, String key, double defaultValue) {
        try { return Double.parseDouble(options.getOrDefault(key, String.valueOf(defaultValue))); }
        catch (NumberFormatException e) { throw new IllegalArgumentException(key + " must be a decimal number"); }
    }

    private static List<String> split(String value) {
        if (value == null || value.isBlank()) return List.of();
        return Arrays.stream(value.split(",")).map(String::trim).filter(s -> !s.isBlank()).toList();
    }

    public static String usage() {
        return "Usage: mvn exec:java -Dexec.args=\"--seed https://example.com --depth 2 --max-pages 100 --threads 4 "
                + "--per-host-concurrency 2 --delay-ms 750 --timeout-sec 12 --retries 2 "
                + "--bloom-capacity 250000 --bloom-fpp 0.01 --keyword java --output reports --profile monitor,extract,audit\"\n"
                + "Options: --seed URL | --seeds URL1,URL2, --allow-domain host1,host2, --include-subdomains, "
                + "--no-sqlite, --sqlite FILE, --depth N, --max-pages N, --threads N, "
                + "--per-host-concurrency N, --delay-ms N, --timeout-sec N, --retries N, "
                + "--max-redirects N, --max-response-bytes N, --max-text-chars N, --max-total-text-chars N, "
                + "--bloom-capacity N, --bloom-fpp P, --keyword TEXT, --output DIR, "
                + "--profile general|monitor|extract|audit|research (comma-separated combinations), "
                + "--recipe JSON_FILE, --monitor-rules JSON_FILE, --list-profiles, --help";
    }
}
