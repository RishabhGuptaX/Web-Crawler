package com.crawler.util;

import java.net.IDN;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/** Canonicalizes URL identity without changing semantically meaningful query parameters. */
public final class UrlNormalizer {
    private UrlNormalizer() { }

    public static URI normalize(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new IllegalArgumentException("URL is empty.");
        }

        try {
            URI input = new URI(raw.trim()).normalize();
            String scheme = input.getScheme();
            if (scheme == null) {
                throw new IllegalArgumentException("URL must include http:// or https://.");
            }
            scheme = scheme.toLowerCase(Locale.ROOT);
            if (!scheme.equals("http") && !scheme.equals("https")) {
                throw new IllegalArgumentException("Only HTTP and HTTPS URLs can be crawled.");
            }
            if (input.getRawUserInfo() != null || (input.getRawAuthority() != null
                    && input.getRawAuthority().contains("@"))) {
                throw new IllegalArgumentException("URL user-info is not accepted.");
            }

            HostPort hostPort = parseHostPort(input);
            String host = hostPort.host();
            int port = hostPort.port();
            if (port == 0 || port > 65535 || port < -1) {
                throw new IllegalArgumentException("URL port must be between 1 and 65535.");
            }
            if ((scheme.equals("http") && port == 80) || (scheme.equals("https") && port == 443)) {
                port = -1;
            }

            String path = input.getRawPath();
            if (path == null || path.isEmpty()) {
                path = "/";
            }

            StringBuilder canonical = new StringBuilder(scheme).append("://");
            if (host.contains(":")) {
                canonical.append('[').append(host).append(']');
            } else {
                canonical.append(host);
            }
            if (port != -1) {
                canonical.append(':').append(port);
            }
            canonical.append(path);
            if (input.getRawQuery() != null) {
                canonical.append('?').append(input.getRawQuery());
            }
            // Fragments intentionally omitted; query strings and their ordering are preserved verbatim.
            return new URI(canonical.toString()).normalize();
        } catch (URISyntaxException exception) {
            throw new IllegalArgumentException("Malformed URL: " + raw, exception);
        }
    }

    public static URI resolve(URI base, String href) {
        if (href == null || href.isBlank()) {
            throw new IllegalArgumentException("Empty hyperlink.");
        }
        try {
            return normalize(base.resolve(new URI(href.trim())).toString());
        } catch (URISyntaxException exception) {
            throw new IllegalArgumentException("Malformed hyperlink: " + href, exception);
        }
    }

    private static HostPort parseHostPort(URI uri) {
        String host = uri.getHost();
        int port = uri.getPort();
        if (host != null) {
            if (host.startsWith("[") && host.endsWith("]")) {
                host = host.substring(1, host.length() - 1);
            }
        } else {
            // URI.getHost() is null for valid Unicode hostnames; convert that host with IDN.
            String authority = uri.getRawAuthority();
            if (authority == null || authority.isBlank()) {
                throw new IllegalArgumentException("URL must contain a valid hostname.");
            }
            if (authority.startsWith("[")) {
                int close = authority.indexOf(']');
                if (close < 0) {
                    throw new IllegalArgumentException("Malformed IPv6 hostname.");
                }
                host = authority.substring(1, close);
                String suffix = authority.substring(close + 1);
                port = suffix.isEmpty() ? -1 : parsePortSuffix(suffix);
            } else {
                int colon = authority.lastIndexOf(':');
                if (colon >= 0 && authority.indexOf(':') == colon) {
                    host = authority.substring(0, colon);
                    port = parsePortSuffix(authority.substring(colon));
                } else {
                    host = authority;
                    port = -1;
                }
            }
        }

        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("URL must contain a valid hostname.");
        }
        if (!host.contains(":")) {
            host = IDN.toASCII(host).toLowerCase(Locale.ROOT);
            if (host.endsWith(".")) {
                host = host.substring(0, host.length() - 1);
            }
            if (host.isBlank()) {
                throw new IllegalArgumentException("URL hostname is invalid.");
            }
        } else {
            host = host.toLowerCase(Locale.ROOT);
        }
        return new HostPort(host, port);
    }

    private static int parsePortSuffix(String suffix) {
        if (!suffix.startsWith(":")) {
            throw new IllegalArgumentException("Malformed URL port.");
        }
        String value = suffix.substring(1);
        if (value.isEmpty()) {
            throw new IllegalArgumentException("URL port is empty.");
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("URL port must be numeric.", exception);
        }
    }

    private record HostPort(String host, int port) { }
}
