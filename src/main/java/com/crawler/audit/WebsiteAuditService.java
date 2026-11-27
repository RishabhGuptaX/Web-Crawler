package com.crawler.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.crawler.model.PageResult;
import com.crawler.util.HtmlSnapshotStore;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Deterministic technical checks against archived HTML and the current crawl result set. */
public final class WebsiteAuditService {
    private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    public AuditResult audit(Path outputDirectory, List<PageResult> pages) throws Exception {
        Files.createDirectories(outputDirectory);
        Map<String, PageResult> pageByUrl = new HashMap<>();
        pages.forEach(p -> pageByUrl.put(p.url().toASCIIString(), p));
        List<AuditFinding> findings = new ArrayList<>();
        int checkedPages = 0;
        for (PageResult page : pages) {
            if (!page.successful()) continue;
            Path html = HtmlSnapshotStore.pathFor(outputDirectory, page.url());
            if (!Files.isRegularFile(html)) continue;
            checkedPages++;
            Document doc = Jsoup.parse(html.toFile(), null, page.url().toString());
            String url = page.url().toASCIIString();
            if (doc.title().isBlank()) add(findings, "MISSING_TITLE", "HIGH", url, "Page has no document title.");
            if (doc.selectFirst("meta[name=description][content]") == null
                    || doc.selectFirst("meta[name=description][content]").attr("content").isBlank()) {
                add(findings, "MISSING_META_DESCRIPTION", "MEDIUM", url, "Page has no non-empty meta description.");
            }
            if (doc.select("h1").isEmpty()) add(findings, "MISSING_H1", "MEDIUM", url, "Page has no H1 heading.");
            if (doc.select("img").stream().anyMatch(image -> !image.hasAttr("alt"))) {
                add(findings, "IMAGE_MISSING_ALT", "MEDIUM", url, "At least one image is missing an alt attribute.");
            }
            if (doc.select("link[rel=canonical][href]").isEmpty()) {
                add(findings, "MISSING_CANONICAL", "LOW", url, "Page has no canonical link element.");
            }
            if (page.duplicateContent()) add(findings, "DUPLICATE_CONTENT", "MEDIUM", url,
                    "The extracted text fingerprint matches content seen at another URL in this crawl.");
            for (var link : page.outgoingLinks()) {
                PageResult target = pageByUrl.get(link.toASCIIString());
                if (target != null && (target.statusCode() == 404 || target.statusCode() == 410)) {
                    add(findings, "BROKEN_INTERNAL_LINK", "HIGH", url,
                            "Link target returned HTTP " + target.statusCode() + ": " + target.url());
                }
            }
        }
        JSON.writeValue(outputDirectory.resolve("website-audit.json").toFile(), findings);
        writeCsv(outputDirectory.resolve("website-audit.csv"), findings);
        writeHtml(outputDirectory.resolve("website-audit.html"), findings, checkedPages);
        long high = findings.stream().filter(f -> f.severity().equals("HIGH")).count();
        return new AuditResult(checkedPages, findings.size(), (int) high, outputDirectory.resolve("website-audit.html"));
    }

    public void writeInfo(Path outputDirectory) throws Exception {
        Files.createDirectories(outputDirectory);
        writeHtml(outputDirectory.resolve("website-audit.html"), List.of(), 0);
        JSON.writeValue(outputDirectory.resolve("website-audit.json").toFile(), List.of());
        writeCsv(outputDirectory.resolve("website-audit.csv"), List.of());
    }

    private void writeCsv(Path file, List<AuditFinding> findings) throws Exception {
        StringBuilder csv = new StringBuilder("issue,severity,page_url,description\n");
        for (AuditFinding f : findings) csv.append(csv(f.issue())).append(',').append(csv(f.severity())).append(',')
                .append(csv(f.pageUrl())).append(',').append(csv(f.description())).append('\n');
        Files.writeString(file, csv.toString(), StandardCharsets.UTF_8);
    }
    private void writeHtml(Path file, List<AuditFinding> findings, int checked) throws Exception {
        StringBuilder rows = new StringBuilder();
        for (AuditFinding f : findings) rows.append("<tr><td>").append(escape(f.issue())).append("</td><td><span class='severity ")
                .append(f.severity().toLowerCase()).append("'>").append(escape(f.severity())).append("</span></td><td class='url'>")
                .append(escape(f.pageUrl())).append("</td><td>").append(escape(f.description())).append("</td></tr>");
        if (findings.isEmpty()) rows.append("<tr><td colspan='4'>No audit findings yet. Run with --profile audit to inspect archived pages.</td></tr>");
        String html = """
                <!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Website Health Audit</title><style>
                :root{--bg:#fbf8f0;--ink:#352d20;--muted:#82765f;--line:#eadfc9;--gold:#bd8b2f;--deep:#8d641e;--panel:#fffdf8;--soft:#f4e8c9}
                *{box-sizing:border-box}body{margin:0;background:radial-gradient(circle at 8% 0,#f3e7c9,transparent 28%),var(--bg);color:var(--ink);font:15px/1.6 Inter,system-ui,sans-serif}main{max-width:1350px;margin:auto;padding:30px 22px}.hero{padding:32px;border-radius:24px;color:#fffaf0;background:linear-gradient(118deg,#514126,#82612d 55%,#bd8b2f)}h1{font-size:36px;margin:0}.hero p{color:#f7edda}.stats,.card{background:var(--panel);border:1px solid var(--line);border-radius:18px;padding:18px;margin:18px 0;box-shadow:0 12px 30px #563e190c}.stats{display:inline-block}table{border-collapse:collapse;width:100%}th,td{text-align:left;padding:12px;border-bottom:1px solid var(--line);vertical-align:top}th{color:#806b43;text-transform:uppercase;font-size:12px}.url{overflow-wrap:anywhere;font-size:12px}.severity{font-size:11px;font-weight:800;border-radius:99px;padding:4px 9px}.high{background:#f2dfd4;color:#8a3e27}.medium{background:#f4e8c9;color:#845d19}.low{background:#eee9da;color:#71613e}.muted{color:var(--muted)}</style></head><body><main>
                <header class="hero"><h1>Website Health Audit</h1><p>Deterministic technical checks on successfully crawled pages. This report is a diagnostic aid, not a complete SEO or accessibility certification.</p></header>
                <div class="stats"><b>HTML pages checked:</b> __CHECKED__ &nbsp; <b>Findings:</b> __FINDINGS__</div><section class="card"><p><a href="website-audit.csv">Download CSV</a> · <a href="website-audit.json">Download JSON</a></p><div style="overflow:auto"><table><thead><tr><th>Issue</th><th>Severity</th><th>Page</th><th>Evidence</th></tr></thead><tbody>__ROWS__</tbody></table></div></section>
                <p class="muted">Checks include title, meta description, H1, missing image alt attributes, canonical link, duplicate text fingerprints and crawled internal 404/410 targets. Images with empty alt attributes and complex WCAG criteria require human judgment and are not declared passing automatically.</p></main></body></html>
                """.replace("__CHECKED__", String.valueOf(checked)).replace("__FINDINGS__", String.valueOf(findings.size())).replace("__ROWS__", rows.toString());
        Files.writeString(file, html, StandardCharsets.UTF_8);
    }
    private static void add(List<AuditFinding> out, String issue, String severity, String url, String description) {
        out.add(new AuditFinding(issue, severity, url, description));
    }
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
    public record AuditFinding(String issue, String severity, String pageUrl, String description) { }
    public record AuditResult(int checkedPages, int findingCount, int highSeverityCount, Path report) { }
}
