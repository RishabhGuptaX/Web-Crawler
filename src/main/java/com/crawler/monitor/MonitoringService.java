package com.crawler.monitor;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.crawler.model.PageResult;
import com.crawler.util.PublicAddressValidator;
import com.crawler.util.HtmlSnapshotStore;
import org.jsoup.Jsoup;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Local snapshot comparison. Detection is deterministic and does not require an AI API. */
public final class MonitoringService {
    private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private static final int STORED_TEXT_LIMIT = 12_000;
    private static final int MAX_WEBHOOK_EVENTS = 100;

    public MonitoringResult compareAndStore(Path stateDirectory, Path outputDirectory,
                                            List<PageResult> pages, MonitorRules rules) throws Exception {
        Files.createDirectories(stateDirectory);
        Files.createDirectories(outputDirectory);
        Path stateFile = stateDirectory.resolve("page-snapshots.json");
        Map<String, Snapshot> previous = readSnapshots(stateFile);
        Map<String, Snapshot> current = new LinkedHashMap<>();
        boolean firstBaseline = previous.isEmpty();
        List<ChangeEvent> changes = new ArrayList<>();
        for (PageResult page : pages) {
            if (!page.successful()) continue;
            String url = page.url().toASCIIString();
            String sourceText = selectedText(page, outputDirectory, rules.selector());
            if (sourceText == null) continue; // no archived DOM: preserve the prior baseline instead of inventing an empty page
            String fingerprint = rules.selector().isBlank() && page.fingerprint() != null
                    ? page.fingerprint() : sha256(sourceText);
            String text = limit(sourceText, STORED_TEXT_LIMIT);
            Snapshot now = new Snapshot(url, page.title(), fingerprint, text, Instant.now().toString(), rules.selector());
            current.put(url, now);
            Snapshot old = previous.get(url);
            if (old == null) {
                boolean notify = !firstBaseline && rules.alertOnNewPages()
                        && matchesRules(now.title() + " " + now.text(), rules);
                changes.add(new ChangeEvent(firstBaseline ? "BASELINE_CREATED" : "NEW_PAGE", url, now.title(), "", snippet(now.text()),
                        text.length(), notify, firstBaseline ? "Initial monitoring baseline" : "New URL observed in this monitoring profile"));
            } else if (!java.util.Objects.equals(old.selector() == null ? "" : old.selector(), rules.selector())) {
                changes.add(new ChangeEvent("SCOPE_CHANGED", url, now.title(), snippet(old.text()), snippet(now.text()),
                        0, false, "Monitoring CSS selector changed; a new baseline was stored without alerting"));
            } else if (!old.fingerprint().equals(fingerprint)) {
                int delta = changedCharacters(old.text(), now.text());
                boolean changeOutsideStoredExcerpt = delta == 0;
                if (changeOutsideStoredExcerpt) {
                    // Fingerprints cover the full extracted page, while retained comparison text is capped.
                    // Do not lose a real change that occurred beyond the stored excerpt.
                    delta = Math.max(1, rules.minimumChangedCharacters());
                }
                boolean notify = delta >= rules.minimumChangedCharacters()
                        && matchesRules(now.title() + " " + now.text(), rules);
                String reason = changeOutsideStoredExcerpt
                        ? "Content fingerprint changed outside the retained comparison excerpt"
                        : "Content fingerprint changed";
                changes.add(new ChangeEvent("CONTENT_CHANGED", url, now.title(), snippet(old.text()),
                        snippet(now.text()), delta, notify, reason));
            }
        }

        // Preserve snapshots for URLs not visited in this run. A smaller crawl budget or
        // a temporary fetch failure must not be interpreted as page deletion.
        Map<String, Snapshot> mergedSnapshots = new LinkedHashMap<>(previous);
        mergedSnapshots.putAll(current);
        writeSnapshots(stateFile, mergedSnapshots);
        List<ChangeEvent> ordered = changes.stream().sorted(Comparator
                .comparing(ChangeEvent::alert).reversed().thenComparing(ChangeEvent::url)).toList();
        writeJson(outputDirectory.resolve("monitoring-changes.json"), ordered);
        writeCsv(outputDirectory.resolve("monitoring-changes.csv"), ordered);
        writeHtml(outputDirectory.resolve("monitoring.html"), ordered, current.size());
        int alertCount = (int) ordered.stream().filter(ChangeEvent::alert).count();
        String webhookResult = sendWebhookIfConfigured(ordered.stream().filter(ChangeEvent::alert).limit(MAX_WEBHOOK_EVENTS).toList());
        return new MonitoringResult(current.size(), ordered.size(), alertCount,
                outputDirectory.resolve("monitoring.html"), webhookResult);
    }

    public void writeInfoPage(Path outputDirectory) throws Exception {
        Files.createDirectories(outputDirectory);
        writeHtml(outputDirectory.resolve("monitoring.html"), List.of(), 0);
        writeJson(outputDirectory.resolve("monitoring-changes.json"), List.of());
        writeCsv(outputDirectory.resolve("monitoring-changes.csv"), List.of());
    }

    private String selectedText(PageResult page, Path outputDirectory, String selector) throws Exception {
        if (selector == null || selector.isBlank()) return page.text();
        Path archivedHtml = HtmlSnapshotStore.pathFor(outputDirectory, page.url());
        if (!Files.isRegularFile(archivedHtml)) return null;
        return Jsoup.parse(archivedHtml.toFile(), null, page.url().toString()).select(selector).text();
    }

    private Map<String, Snapshot> readSnapshots(Path file) throws Exception {
        if (!Files.exists(file)) return Map.of();
        return JSON.readValue(file.toFile(), new TypeReference<>() { });
    }

    private void writeSnapshots(Path file, Map<String, Snapshot> snapshots) throws Exception {
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        JSON.writeValue(temp.toFile(), snapshots);
        try { Files.move(temp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE); }
        catch (java.nio.file.AtomicMoveNotSupportedException e) { Files.move(temp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
    }

    private void writeJson(Path file, List<ChangeEvent> events) throws Exception { JSON.writeValue(file.toFile(), events); }

    private void writeCsv(Path file, List<ChangeEvent> events) throws Exception {
        StringBuilder out = new StringBuilder("change_type,url,title,alert,changed_characters,old_snippet,new_snippet,reason\n");
        for (ChangeEvent event : events) out.append(csv(event.type())).append(',').append(csv(event.url())).append(',')
                .append(csv(event.title())).append(',').append(event.alert()).append(',').append(event.changedCharacters()).append(',')
                .append(csv(event.oldSnippet())).append(',').append(csv(event.newSnippet())).append(',').append(csv(event.reason())).append('\n');
        Files.writeString(file, out.toString(), StandardCharsets.UTF_8);
    }

    private void writeHtml(Path file, List<ChangeEvent> events, int currentPages) throws Exception {
        StringBuilder cards = new StringBuilder();
        for (ChangeEvent event : events) {
            cards.append("<article class='card'><span class='tag'>").append(escape(event.type())).append("</span><span class='flag'>")
                    .append(event.alert() ? "Alert matched" : "Recorded").append("</span><h2>")
                    .append(escape(event.title().isBlank() ? event.url() : event.title())).append("</h2><p class='url'>")
                    .append("<a href='").append(escape(event.url())).append("' target='_blank' rel='noopener noreferrer'>")
                    .append(escape(event.url())).append("</a></p><p>").append(escape(event.reason())).append(" · ")
                    .append(event.changedCharacters()).append(" changed characters</p><div class='diff'><div><b>Previous</b><p>")
                    .append(escape(event.oldSnippet())).append("</p></div><div><b>Current</b><p>")
                    .append(escape(event.newSnippet())).append("</p></div></div></article>");
        }
        if (events.isEmpty()) cards.append("<article class='card empty'><h2>No content changes detected</h2><p>Pages fetched successfully in this run were compared with the latest stored snapshots. The first run establishes a baseline.</p></article>");
        String html = """
                <!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Website Watchtower</title><style>
                :root{--bg:#fbf8f0;--ink:#352d20;--muted:#82765f;--line:#eadfc9;--gold:#bd8b2f;--golddeep:#8d641e;--panel:#fffdf8;--soft:#f4e8c9}
                *{box-sizing:border-box}body{margin:0;background:radial-gradient(circle at 8% 0,#f3e7c9,transparent 28%),var(--bg);color:var(--ink);font:15px/1.6 Inter,system-ui,sans-serif}main{max-width:1200px;margin:auto;padding:30px 22px}.hero{padding:32px;border-radius:24px;color:#fffaf0;background:linear-gradient(118deg,#514126,#82612d 55%,#bd8b2f)}h1{font-size:36px;margin:0}.hero p{color:#f7edda}.stats{display:flex;gap:12px;flex-wrap:wrap;margin:18px 0}.stat{background:var(--panel);border:1px solid var(--line);border-radius:14px;padding:13px 18px}.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(320px,1fr));gap:16px}.card{background:var(--panel);border:1px solid var(--line);border-radius:18px;padding:20px;box-shadow:0 12px 30px #563e190c}.tag,.flag{display:inline-block;border-radius:99px;padding:4px 10px;font-size:11px;font-weight:800;background:var(--soft);color:var(--golddeep)}.flag{margin-left:8px;background:#eee4d2;color:#665238}h2{font-size:19px;margin:12px 0 4px}.url{overflow-wrap:anywhere;font-size:12px}.url a{color:var(--golddeep)}.muted{color:var(--muted)}.diff{display:grid;grid-template-columns:1fr 1fr;gap:10px}.diff>div{background:#f8f1e4;border-radius:12px;padding:12px;min-width:0}.diff p{overflow-wrap:anywhere;white-space:pre-wrap;color:#63543b;font-size:13px}.empty{grid-column:1/-1}nav a{color:var(--golddeep)}@media(max-width:650px){.diff{grid-template-columns:1fr}main{padding:14px}.hero{padding:24px}}
                </style></head><body><main><header class="hero"><h1>Website Watchtower</h1><p>Deterministic page snapshot comparison with optional keyword-based alert rules. This is a report from one crawl run, not a continuously running monitor.</p></header>
                <div class="stats"><div class="stat"><b>Successful pages:</b> __COUNT__</div><div class="stat"><b>Detected changes:</b> __CHANGES__</div><div class="stat"><b>Matching alerts:</b> __ALERTS__</div></div><div class="grid">__CARDS__</div><p class="muted">Snapshots are saved between runs in data/monitoring/page-snapshots.json. Run the same monitor profile again to compare newer versions.</p></main></body></html>
                """.replace("__COUNT__", String.valueOf(currentPages)).replace("__CHANGES__", String.valueOf(events.size()))
                .replace("__ALERTS__", String.valueOf(events.stream().filter(ChangeEvent::alert).count())).replace("__CARDS__", cards.toString());
        Files.writeString(file, html, StandardCharsets.UTF_8);
    }

    private String sendWebhookIfConfigured(List<ChangeEvent> events) {
        String configured = System.getenv("CRAWLER_ALERT_WEBHOOK_URL");
        if (configured == null || configured.isBlank() || events.isEmpty()) return "not configured";
        try {
            URI uri = URI.create(configured.trim());
            if (!"https".equalsIgnoreCase(uri.getScheme())) return "skipped: webhook must use HTTPS";
            PublicAddressValidator.validatePublic(uri, false);
            Map<String, Object> payload = Map.of("source", "Advanced Web Crawler", "eventCount", events.size(), "events", events);
            HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(payload))).build();
            HttpResponse<String> response = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                    .followRedirects(HttpClient.Redirect.NEVER).build().send(request, HttpResponse.BodyHandlers.ofString());
            return "HTTP " + response.statusCode();
        } catch (Exception e) {
            return "failed: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
    }

    private static boolean matchesRules(String content, MonitorRules rules) {
        String lower = content.toLowerCase(Locale.ROOT);
        if (rules.excludeKeywords().stream().anyMatch(k -> lower.contains(k.toLowerCase(Locale.ROOT)))) return false;
        return rules.includeKeywords().isEmpty()
                || rules.includeKeywords().stream().anyMatch(k -> lower.contains(k.toLowerCase(Locale.ROOT)));
    }

    private static int changedCharacters(String before, String after) {
        int prefix = 0, maxPrefix = Math.min(before.length(), after.length());
        while (prefix < maxPrefix && before.charAt(prefix) == after.charAt(prefix)) prefix++;
        int suffix = 0;
        while (suffix < before.length() - prefix && suffix < after.length() - prefix
                && before.charAt(before.length() - 1 - suffix) == after.charAt(after.length() - 1 - suffix)) suffix++;
        return (before.length() - prefix - suffix) + (after.length() - prefix - suffix);
    }

    private static String snippet(String text) { return text == null ? "" : text.substring(0, Math.min(text.length(), 450)); }
    private static String limit(String value, int max) { return value.length() <= max ? value : value.substring(0, max); }
    private static String sha256(String value) throws Exception { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
    private static String csv(String value) {
        if (value == null) return "\"\"";
        String s = value.replace("\r", " ").replace("\n", " ");
        if (!s.isEmpty() && "=+-@".indexOf(s.charAt(0)) >= 0) s = "'" + s;
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }
    private static String escape(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }

    public record Snapshot(String url, String title, String fingerprint, String text, String storedAt, String selector) { }
    public record ChangeEvent(String type, String url, String title, String oldSnippet, String newSnippet,
                              int changedCharacters, boolean alert, String reason) { }
    public record MonitoringResult(int pagesCompared, int changes, int alerts, Path report, String webhookStatus) { }
}
