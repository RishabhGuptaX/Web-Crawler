package com.crawler.util;

import java.net.IDN;
import java.net.URI;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/** Applies an exact-host allowlist unless subdomain inclusion is explicitly enabled. */
public final class DomainScope {
    private final Set<String> hosts;
    private final boolean includeSubdomains;

    public DomainScope(Set<String> hosts, boolean includeSubdomains) {
        this.hosts = hosts.stream()
                .map(DomainScope::normalizeHostForScope)
                .collect(Collectors.toUnmodifiableSet());
        this.includeSubdomains = includeSubdomains;
    }

    public boolean allows(URI uri) {
        String host = uri.getHost();
        if (host == null) return false;
        String normalized = normalizeHostForScope(host);
        return hosts.stream().anyMatch(base -> normalized.equals(base)
                || (includeSubdomains && !base.contains(":") && normalized.endsWith("." + base)));
    }

    public Set<String> hosts() {
        return hosts;
    }

    public static String normalizeHostForScope(String host) {
        String value = host;
        if (value.startsWith("[") && value.endsWith("]")) {
            value = value.substring(1, value.length() - 1);
        }
        value = value.toLowerCase(Locale.ROOT);
        if (value.contains(":")) return value; // IPv6 literal
        if (value.endsWith(".")) value = value.substring(0, value.length() - 1);
        return IDN.toASCII(value).toLowerCase(Locale.ROOT);
    }
}
