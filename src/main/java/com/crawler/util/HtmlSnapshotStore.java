package com.crawler.util;

import java.io.IOException;
import java.net.URI;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.concurrent.atomic.AtomicLong;

/** Bounded archive of raw HTML used by selector extraction and website audits. */
public final class HtmlSnapshotStore {
    private final Path directory;
    private final long totalLimitBytes;
    private final int perPageLimitBytes;
    private final AtomicLong retainedBytes = new AtomicLong();

    public HtmlSnapshotStore(Path outputDirectory, long totalLimitBytes, int perPageLimitBytes) {
        this.directory = outputDirectory.resolve("html-snapshots");
        this.totalLimitBytes = Math.max(0, totalLimitBytes);
        this.perPageLimitBytes = Math.max(1, perPageLimitBytes);
        if (Files.isDirectory(directory)) {
            try (var paths = Files.walk(directory)) {
                long existing = paths.filter(Files::isRegularFile).mapToLong(path -> {
                    try { return Files.size(path); } catch (IOException ignored) { return 0L; }
                }).sum();
                retainedBytes.set(existing);
            } catch (IOException ignored) {
                retainedBytes.set(totalLimitBytes);
            }
        }
    }

    public synchronized boolean save(URI url, byte[] html) throws IOException {
        if (url == null || html == null || html.length == 0 || html.length > perPageLimitBytes) return false;
        Files.createDirectories(directory);
        Path target = directory.resolve(sha256(url.toASCIIString()) + ".html");
        long previousSize = Files.isRegularFile(target) ? Files.size(target) : 0L;
        long delta = html.length - previousSize;
        long after = retainedBytes.addAndGet(delta);
        if (after > totalLimitBytes && delta > 0) {
            retainedBytes.addAndGet(-delta);
            return false;
        }
        Path temporary = null;
        try {
            temporary = Files.createTempFile(directory, "snapshot-", ".tmp");
            Files.write(temporary, html);
            try {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException exception) {
            retainedBytes.addAndGet(-delta);
            throw exception;
        } finally {
            if (temporary != null) Files.deleteIfExists(temporary);
        }
    }

    public static Path pathFor(Path outputDirectory, URI url) {
        return outputDirectory.resolve("html-snapshots").resolve(sha256(url.toASCIIString()) + ".html");
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (Exception impossible) {
            throw new IllegalStateException("SHA-256 is unavailable", impossible);
        }
    }
}
