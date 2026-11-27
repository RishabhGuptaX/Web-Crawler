package com.crawler.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class HtmlSnapshotStoreTest {
    @TempDir Path temp;
    @Test void archivesByCanonicalUrlWithConfiguredBudget() throws Exception {
        URI url = URI.create("https://example.org/a");
        var store = new HtmlSnapshotStore(temp, 100, 80);
        assertTrue(store.save(url, "<html>ok</html>".getBytes()));
        assertTrue(Files.exists(HtmlSnapshotStore.pathFor(temp, url)));
        assertFalse(store.save(URI.create("https://example.org/b"), new byte[90]));
    }
    @Test void updatesAnExistingUrlSnapshotWhenContentChanges() throws Exception {
        URI url = URI.create("https://example.org/update");
        var store = new HtmlSnapshotStore(temp, 100, 90);
        assertTrue(store.save(url, "<p>old</p>".getBytes()));
        assertTrue(store.save(url, "<p>new and longer</p>".getBytes()));
        assertEquals("<p>new and longer</p>", Files.readString(HtmlSnapshotStore.pathFor(temp, url)));
    }

}
