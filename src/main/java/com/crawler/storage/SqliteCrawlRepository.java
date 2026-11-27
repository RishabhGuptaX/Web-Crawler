package com.crawler.storage;

import com.crawler.model.CrawlEdge;
import com.crawler.model.CrawlStatus;
import com.crawler.model.PageResult;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** SQLite repository with uniqueness constraints and per-page transactional writes. */
public final class SqliteCrawlRepository implements CrawlRepository {
    private final Connection connection;

    public SqliteCrawlRepository(Path databaseFile) {
        try {
            Path absoluteFile = databaseFile.toAbsolutePath();
            Files.createDirectories(absoluteFile.getParent());
            this.connection = DriverManager.getConnection("jdbc:sqlite:" + absoluteFile);
            initializeSchema();
        } catch (Exception exception) {
            throw new IllegalStateException("Could not initialize SQLite repository: " + exception.getMessage(), exception);
        }
    }

    private void initializeSchema() throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS pages (
                        url TEXT PRIMARY KEY,
                        final_url TEXT,
                        depth INTEGER NOT NULL,
                        status_code INTEGER NOT NULL,
                        content_type TEXT,
                        title TEXT,
                        page_text TEXT,
                        duration_ms INTEGER NOT NULL,
                        fingerprint TEXT,
                        duplicate_content INTEGER NOT NULL,
                        crawl_status TEXT NOT NULL,
                        retries INTEGER NOT NULL,
                        crawled_at TEXT NOT NULL,
                        error TEXT
                    )
                    """);
            statement.executeUpdate("""
                    CREATE TABLE IF NOT EXISTS edges (
                        source TEXT NOT NULL,
                        target TEXT NOT NULL,
                        PRIMARY KEY (source, target)
                    )
                    """);
            statement.executeUpdate("CREATE INDEX IF NOT EXISTS idx_pages_depth ON pages(depth)");
            statement.executeUpdate("CREATE INDEX IF NOT EXISTS idx_pages_status ON pages(crawl_status)");
        }
    }

    @Override
    public synchronized void savePage(PageResult page) {
        transaction(() -> insertPage(page), "SQLite page write failed");
    }

    @Override
    public synchronized void saveEdge(CrawlEdge edge) {
        transaction(() -> insertEdge(edge), "SQLite edge write failed");
    }

    @Override
    public synchronized void savePageAndEdges(PageResult page, List<CrawlEdge> edges) {
        transaction(() -> {
            insertPage(page);
            for (CrawlEdge edge : edges) insertEdge(edge);
        }, "SQLite page/edge transaction failed");
    }

    private void insertPage(PageResult page) throws SQLException {
        String sql = """
                INSERT OR REPLACE INTO pages (
                    url, final_url, depth, status_code, content_type, title, page_text,
                    duration_ms, fingerprint, duplicate_content, crawl_status, retries, crawled_at, error
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, page.url().toString());
            statement.setString(2, page.finalUrl() == null ? "" : page.finalUrl().toString());
            statement.setInt(3, page.depth());
            statement.setInt(4, page.statusCode());
            statement.setString(5, page.contentType());
            statement.setString(6, page.title());
            statement.setString(7, page.text());
            statement.setLong(8, page.fetchDurationMillis());
            statement.setString(9, page.fingerprint());
            statement.setInt(10, page.duplicateContent() ? 1 : 0);
            statement.setString(11, page.status().name());
            statement.setInt(12, page.retryCount());
            statement.setString(13, page.crawledAt().toString());
            statement.setString(14, page.error());
            statement.executeUpdate();
        }
    }

    private void insertEdge(CrawlEdge edge) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT OR IGNORE INTO edges(source, target) VALUES (?, ?)")) {
            statement.setString(1, edge.source().toString());
            statement.setString(2, edge.target().toString());
            statement.executeUpdate();
        }
    }

    private void transaction(SqlAction action, String errorMessage) {
        boolean originalAutoCommit = true;
        try {
            originalAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            action.run();
            connection.commit();
        } catch (SQLException exception) {
            try {
                connection.rollback();
            } catch (SQLException rollbackFailure) {
                exception.addSuppressed(rollbackFailure);
            }
            throw new IllegalStateException(errorMessage, exception);
        } finally {
            try {
                connection.setAutoCommit(originalAutoCommit);
            } catch (SQLException restoreFailure) {
                throw new IllegalStateException("Could not restore SQLite transaction mode", restoreFailure);
            }
        }
    }

    @Override
    public synchronized List<PageResult> pages() {
        Map<URI, List<URI>> outgoing = new HashMap<>();
        for (CrawlEdge edge : readEdges()) {
            outgoing.computeIfAbsent(edge.source(), ignored -> new ArrayList<>()).add(edge.target());
        }

        List<PageResult> result = new ArrayList<>();
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT * FROM pages ORDER BY depth, url")) {
            while (rows.next()) {
                URI url = URI.create(rows.getString("url"));
                String finalUrl = rows.getString("final_url");
                String timestamp = rows.getString("crawled_at");
                result.add(new PageResult(
                        url,
                        finalUrl == null || finalUrl.isBlank() ? null : URI.create(finalUrl),
                        rows.getInt("depth"),
                        rows.getInt("status_code"),
                        rows.getString("content_type"),
                        rows.getString("title"),
                        rows.getString("page_text"),
                        outgoing.getOrDefault(url, List.of()),
                        rows.getLong("duration_ms"),
                        rows.getString("fingerprint"),
                        rows.getInt("duplicate_content") != 0,
                        CrawlStatus.valueOf(rows.getString("crawl_status")),
                        rows.getInt("retries"),
                        Instant.parse(timestamp),
                        rows.getString("error")));
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("SQLite page read failed", exception);
        }
        return List.copyOf(result);
    }

    @Override
    public synchronized List<CrawlEdge> edges() {
        return readEdges();
    }

    private List<CrawlEdge> readEdges() {
        List<CrawlEdge> result = new ArrayList<>();
        try (Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery("SELECT source, target FROM edges ORDER BY source, target")) {
            while (rows.next()) {
                result.add(new CrawlEdge(URI.create(rows.getString(1)), URI.create(rows.getString(2))));
            }
        } catch (SQLException exception) {
            throw new IllegalStateException("SQLite edge read failed", exception);
        }
        return List.copyOf(result);
    }

    @Override
    public synchronized void close() {
        try {
            connection.close();
        } catch (SQLException exception) {
            throw new IllegalStateException("SQLite close failed", exception);
        }
    }

    @FunctionalInterface
    private interface SqlAction {
        void run() throws SQLException;
    }
}
