package com.crawler.reporting;

import com.crawler.model.PageResult;
import com.crawler.treasure.TreasureHunt;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class CsvReporter {
    public Path writePages(Path directory, List<PageResult> pages) throws IOException {
        Files.createDirectories(directory);
        Path output = directory.resolve("pages.csv");
        try (BufferedWriter writer = Files.newBufferedWriter(output, StandardCharsets.UTF_8)) {
            writer.write("url,final_url,title,http_status,status,depth,fetch_duration_ms,fingerprint,duplicate_content,outgoing_links,retries,error,crawl_timestamp\n");
            for (PageResult page : pages) {
                row(writer, page.url(), page.finalUrl(), page.title(), page.statusCode(), page.status(), page.depth(),
                        page.fetchDurationMillis(), page.fingerprint(), page.duplicateContent(), page.outgoingLinks().size(),
                        page.retryCount(), page.error(), page.crawledAt());
            }
        }
        return output;
    }

    public Path writeMatches(Path directory, List<TreasureHunt.Match> matches) throws IOException {
        Files.createDirectories(directory);
        Path output = directory.resolve("treasure-hunt.csv");
        try (BufferedWriter writer = Files.newBufferedWriter(output, StandardCharsets.UTF_8)) {
            writer.write("url,title,depth,snippet\n");
            for (TreasureHunt.Match match : matches) row(writer, match.url(), match.title(), match.depth(), match.snippet());
        }
        return output;
    }

    private static void row(BufferedWriter writer, Object... values) throws IOException {
        for (int i = 0; i < values.length; i++) {
            if (i > 0) writer.write(',');
            String value = values[i] == null ? "" : values[i].toString();
            String leading = value.stripLeading();
            if (!leading.isEmpty() && "=+-@".indexOf(leading.charAt(0)) >= 0) value = "'" + value;
            writer.write('"');
            writer.write(value.replace("\"", "\"\""));
            writer.write('"');
        }
        writer.write('\n');
    }
}
