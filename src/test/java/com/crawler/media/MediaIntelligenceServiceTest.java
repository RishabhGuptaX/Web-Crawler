package com.crawler.media;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class MediaIntelligenceServiceTest {
    @TempDir Path directory;

    @Test void enabledGalleryUsesTheSharedThemeAndEscapesModelOutput() throws Exception {
        MediaIntelligenceService service = new MediaIntelligenceService(null);
        MediaAnalysis record = new MediaAnalysis(
                java.net.URI.create("https://example.com/docs"),
                java.net.URI.create("https://example.com/diagram.png"),
                "media/example.png", "abc123", "image/png", "diagram",
                "architecture_diagram", "<script>alert(1)</script>", "API Gateway & services",
                "[]", "ANALYZED", null);
        service.writeReports(directory, java.util.List.of(record));
        String html = Files.readString(directory.resolve("visual-intelligence.html"));
        assertTrue(html.contains("#fbf8f0"));
        assertTrue(html.contains("#bd8b2f"));
        assertTrue(html.contains("#514126"));
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;"));
        assertFalse(html.contains("<script>alert(1)</script>"));
        assertTrue(Files.exists(directory.resolve("visual-intelligence.json")));
        assertTrue(Files.exists(directory.resolve("visual-intelligence.csv")));
    }

    @Test void disabledReportUsesTheSharedIvoryAndGoldTheme() throws Exception {
        MediaIntelligenceService service = new MediaIntelligenceService(null);
        service.writeDisabledReport(directory, 12);
        String html = Files.readString(directory.resolve("visual-intelligence.html"));
        assertTrue(html.contains("#fbf8f0"));
        assertTrue(html.contains("#bd8b2f"));
        assertTrue(html.contains("#514126"));
        assertTrue(html.contains("12 image reference(s)"));
        assertFalse(html.contains("#f3f6fb"));
        assertTrue(html.contains("CRAWLER_VISION_ENABLED=true"));
    }
}
