package com.crawler;

import com.crawler.cli.CommandLineRunner;
import com.crawler.cli.CrawlerWizard;
import com.crawler.config.ConfigValidator;
import com.crawler.config.CrawlerConfig;
import com.crawler.core.CrawlCoordinator;
import com.crawler.metrics.CrawlMetrics;
import com.crawler.media.MediaIntelligenceService;
import com.crawler.profile.GoalProfile;
import com.crawler.profile.GoalProfileService;
import com.crawler.monitor.MonitorRules;
import com.crawler.monitor.MonitoringService;
import com.crawler.extract.DataExtractionService;
import com.crawler.extract.ExtractionRecipe;
import com.crawler.audit.WebsiteAuditService;
import com.crawler.model.PageResult;
import com.crawler.reporting.CsvReporter;
import com.crawler.reporting.DashboardGenerator;
import com.crawler.storage.CrawlRepository;
import com.crawler.storage.InMemoryCrawlRepository;
import com.crawler.storage.SqliteCrawlRepository;
import com.crawler.treasure.TreasureHunt;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Scanner;
import java.util.Set;
import java.util.concurrent.CancellationException;

/** Application entry point. */
public final class Main {
    private static final Logger log = LoggerFactory.getLogger(Main.class);

    private Main() { }

    public static void main(String[] args) {
        if (args.length == 1 && args[0].equals("--help")) {
            System.out.println(CommandLineRunner.usage());
            return;
        }

        CrawlRepository repository = null;
        int exitCode = 0;
        try {
            GoalProfileService profileService = new GoalProfileService();
            Path profileDirectory = Path.of("data", "profiles");
            if (args.length == 1 && args[0].equals("--list-profiles")) {
                profileService.available(profileDirectory).forEach(p ->
                        System.out.printf("%-12s %-24s %s%n", p.id(), p.label(), p.description()));
                return;
            }
            String profileSpec = optionValue(args, "--profile", "general");
            String recipeOption = optionValue(args, "--recipe", "");
            String monitorRulesOption = optionValue(args, "--monitor-rules", "data/monitoring-rules.json");
            String[] crawlArgs = removeOptions(args, Set.of("--profile", "--recipe", "--monitor-rules"));
            List<GoalProfile> profiles = profileService.resolve(profileSpec, profileDirectory);
            CrawlerConfig config;
            if (crawlArgs.length == 0) {
                try (Scanner scanner = new Scanner(System.in)) {
                    System.out.print("Goal profile [general/monitor/extract/audit/research] [general]: ");
                    String selected = scanner.nextLine().trim();
                    if (!selected.isBlank()) profiles = profileService.resolve(selected, profileDirectory);
                    config = ConfigValidator.validate(new CrawlerWizard(scanner).run());
                }
            } else {
                config = CommandLineRunner.parse(crawlArgs);
            }

            System.out.println("\nStarting Advanced Web Crawler");
            System.out.println("  Workers: " + config.workerThreads());
            System.out.println("  Per-host concurrency: " + config.maxConcurrentPerHost());
            System.out.println("  Domain scope: " + config.allowedHosts()
                    + (config.includeSubdomains() ? " (+ subdomains)" : " (exact hosts)"));
            System.out.println("  Max depth / scheduled URLs: " + config.maxDepth() + " / " + config.maxPages());
            System.out.println("  Goal profiles: " + profiles.stream().map(GoalProfile::id).toList());

            repository = config.persistToSqlite()
                    ? new SqliteCrawlRepository(config.sqliteFile())
                    : new InMemoryCrawlRepository();
            CrawlCoordinator crawler = new CrawlCoordinator(config, repository);
            Runtime.getRuntime().addShutdownHook(new Thread(
                    () -> crawler.cancelAndAwait(java.time.Duration.ofSeconds(40)), "crawler-shutdown"));

            List<PageResult> pages = crawler.crawl();
            CrawlMetrics metrics = crawler.metrics();
            List<TreasureHunt.Match> matches = TreasureHunt.search(pages, config.keyword());
            CsvReporter csvReporter = new CsvReporter();
            Path pagesCsv = csvReporter.writePages(config.outputDirectory(), pages);
            Path matchesCsv = csvReporter.writeMatches(config.outputDirectory(), matches);

            Map<String, Long> bloomStats = Map.of(
                    "checks", crawler.deduplication().membershipChecks(),
                    "positives", crawler.deduplication().bloomPositives(),
                    "falsePositives", crawler.deduplication().observedFalsePositives(),
                    "memoryBytes", (long) crawler.deduplication().bloomMemoryBytes(),
                    "bits", crawler.deduplication().bloomBits(),
                    "hashes", (long) crawler.deduplication().bloomHashes());
            Path dashboard = new DashboardGenerator().generate(
                    config.outputDirectory(), pages, crawler.edges(), metrics, bloomStats, matches);
            MediaIntelligenceService mediaService = new MediaIntelligenceService(crawler.mediaFetcher());
            if (mediaService.enabled()) {
                try {
                    var mediaResults = mediaService.analyze(crawler.mediaCandidates(), config.outputDirectory());
                    System.out.println("Visual Intelligence: " + mediaResults.size()
                            + " image record(s) -> " + config.outputDirectory().resolve("visual-intelligence.html").toAbsolutePath());
                } catch (Exception mediaError) {
                    log.warn("Optional visual analysis failed; crawl results are preserved: {}", mediaError.getMessage());
                    System.out.println("Visual Intelligence skipped: " + mediaError.getMessage());
                }
            } else {
                mediaService.writeDisabledReport(config.outputDirectory(), crawler.mediaCandidates().size());
                System.out.println("Visual Intelligence disabled (set CRAWLER_VISION_ENABLED=true and GROQ_API_KEY to enable).");
            }

            Path profilesReport = profileService.generateCatalog(config.outputDirectory(), profileService.available(profileDirectory));
            Set<String> modules = new java.util.HashSet<>();
            profiles.forEach(profile -> modules.addAll(profile.modules()));

            MonitoringService monitoring = new MonitoringService();
            if (modules.contains("monitor")) {
                MonitorRules rules = MonitorRules.load(Path.of(monitorRulesOption));
                var result = monitoring.compareAndStore(Path.of("data", "monitoring"), config.outputDirectory(), pages, rules);
                System.out.println("Watchtower: " + result.changes() + " change(s), " + result.alerts()
                        + " alert(s); webhook " + result.webhookStatus());
            } else {
                monitoring.writeInfoPage(config.outputDirectory());
            }

            DataExtractionService extraction = new DataExtractionService();
            ExtractionRecipe recipe = recipeOption.isBlank() ? extraction.defaultRecipe() : extraction.loadRecipe(Path.of(recipeOption));
            if (modules.contains("extract") || !recipeOption.isBlank()) {
                var result = extraction.extract(config.outputDirectory(), pages, recipe);
                System.out.println("Extraction: " + result.records() + " record(s) -> " + result.csv().toAbsolutePath());
            } else {
                extraction.writeStudioInfo(config.outputDirectory(), recipe);
            }

            WebsiteAuditService audit = new WebsiteAuditService();
            if (modules.contains("audit")) {
                var result = audit.audit(config.outputDirectory(), pages);
                System.out.println("Website audit: " + result.findingCount() + " finding(s), "
                        + result.highSeverityCount() + " high severity -> " + result.report().toAbsolutePath());
            } else {
                audit.writeInfo(config.outputDirectory());
            }

            System.out.println("Goal profiles: " + profilesReport.toAbsolutePath());
            System.out.printf("%nCrawl finished: %d processed | %d successful | %d failed | %.2f pages/sec%n",
                    metrics.processedCount(), metrics.successCount(), metrics.failedCount(), metrics.pagesPerSecond());
            System.out.printf("Discovered: %d | Scheduled: %d | Duplicate URLs: %d | Duplicate content: %d%n",
                    metrics.discovered(), metrics.scheduledCount(), metrics.duplicateUrlCount(),
                    metrics.duplicateContentCount());
            System.out.println("Dashboard: " + dashboard.toAbsolutePath());
            System.out.println("Pages CSV: " + pagesCsv.toAbsolutePath());
            System.out.println("Treasure Hunt CSV: " + matchesCsv.toAbsolutePath());
            System.out.println("SQLite database: " + (config.persistToSqlite()
                    ? config.sqliteFile().toAbsolutePath() : "disabled"));
        } catch (CancellationException exception) {
            System.out.println(exception.getMessage());
        } catch (Exception exception) {
            log.error("Crawler failed: {}", exception.getMessage(), exception);
            System.err.println("Error: " + exception.getMessage());
            System.err.println(CommandLineRunner.usage());
            exitCode = 2;
        } finally {
            if (repository != null) {
                try {
                    repository.close();
                } catch (Exception exception) {
                    log.warn("Repository close issue", exception);
                    if (exitCode == 0) exitCode = 3;
                }
            }
        }

        if (exitCode != 0) {
            System.exit(exitCode);
        }
    }

    private static String optionValue(String[] args, String option, String fallback) {
        String value = fallback;
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals(option)) {
                if (i + 1 >= args.length || args[i + 1].startsWith("--")) {
                    throw new IllegalArgumentException("Missing value for " + option);
                }
                value = args[++i];
            }
        }
        return value;
    }

    private static String[] removeOptions(String[] args, Set<String> options) {
        java.util.List<String> remaining = new java.util.ArrayList<>();
        for (int i = 0; i < args.length; i++) {
            if (options.contains(args[i])) {
                if (i + 1 >= args.length) throw new IllegalArgumentException("Missing value for " + args[i]);
                i++;
            } else {
                remaining.add(args[i]);
            }
        }
        return remaining.toArray(String[]::new);
    }

}
