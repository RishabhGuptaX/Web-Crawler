package com.crawler.util;

import org.junit.jupiter.api.Test;
import java.net.URI;
import java.util.Set;
import static org.junit.jupiter.api.Assertions.*;

class DomainScopeTest {
    @Test void exactHostDoesNotImplicitlyAllowSubdomains() {
        var scope = new DomainScope(Set.of("example.com"), false);
        assertTrue(scope.allows(URI.create("https://example.com/a")));
        assertFalse(scope.allows(URI.create("https://docs.example.com/a")));
        assertFalse(scope.allows(URI.create("https://notexample.com/a")));
    }
    @Test void explicitSubdomainPolicyUsesLabelBoundary() {
        var scope = new DomainScope(Set.of("example.com"), true);
        assertTrue(scope.allows(URI.create("https://docs.example.com/a")));
        assertFalse(scope.allows(URI.create("https://badexample.com/a")));
    }
}
