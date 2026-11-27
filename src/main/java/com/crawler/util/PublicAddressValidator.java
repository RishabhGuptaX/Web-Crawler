package com.crawler.util;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Arrays;

/** Rejects local, private and selected special-use destinations before requests/redirects. */
public final class PublicAddressValidator {
    private PublicAddressValidator() { }

    public static void validatePublic(URI uri, boolean allowPrivateForLocalTests) throws UnknownHostException {
        String host = uri.getHost();
        if (host == null) {
            throw new UnknownHostException("URL has no hostname");
        }
        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
        }
        if (allowPrivateForLocalTests) {
            return;
        }
        if (host.equalsIgnoreCase("localhost")
                || host.endsWith(".localhost")
                || host.endsWith(".local")) {
            throw new SecurityException("Local hostnames are blocked: " + host);
        }

        InetAddress[] addresses = InetAddress.getAllByName(host);
        if (addresses.length == 0) {
            throw new UnknownHostException("Hostname did not resolve: " + host);
        }
        // Reject the hostname if any answer is non-public, rather than picking a public answer.
        for (InetAddress address : addresses) {
            if (!isPublic(address)) {
                throw new SecurityException(
                        "Non-public destination address blocked: " + address.getHostAddress());
            }
        }
    }

    static boolean isPublic(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress()
                || address.isLinkLocalAddress() || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return false;
        }

        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            int first = bytes[0] & 0xff;
            int second = bytes[1] & 0xff;
            int third = bytes[2] & 0xff;

            if (first == 0 || first == 10 || first == 127 || first >= 224) return false;
            if (first == 100 && second >= 64 && second <= 127) return false; // CGNAT
            if (first == 169 && second == 254) return false; // link-local / cloud metadata
            if (first == 172 && second >= 16 && second <= 31) return false;
            if (first == 192 && (second == 0 || second == 168)) return false;
            if (first == 192 && second == 88 && third == 99) return false; // 6to4 relay anycast
            if (first == 198 && (second == 18 || second == 19
                    || (second == 51 && third == 100))) return false;
            if (first == 203 && second == 0 && third == 113) return false;
            return !(first == 255 && second == 255 && third == 255);
        }

        // IPv6 unique-local, documentation, transition and translation prefixes.
        int first = bytes[0] & 0xff;
        int second = bytes[1] & 0xff;
        int third = bytes[2] & 0xff;
        int fourth = bytes[3] & 0xff;
        if ((first & 0xfe) == 0xfc) return false; // fc00::/7
        if (first == 0x20 && second == 0x01 && third == 0x0d && fourth == 0xb8) return false; // 2001:db8::/32
        if (first == 0x20 && second == 0x01 && (third & 0xfe) == 0x00) return false; // 2001::/23 special use
        if (first == 0x20 && second == 0x02) return false; // 2002::/16 6to4
        if (first == 0x3f && second == 0xff) return false; // 3fff::/20 documentation
        if (bytes.length == 16 && first == 0x00 && second == 0x64 && third == 0xff && fourth == 0x9b
                && allZeroRange(bytes, 4, 12)) return false; // 64:ff9b::/96 well-known NAT64
        if (bytes.length == 16 && (bytes[0] & 0xff) == 0x00 && (bytes[1] & 0xff) == 0x64
                && (bytes[2] & 0xff) == 0xff && (bytes[3] & 0xff) == 0x9b
                && bytes[4] == 0x00 && bytes[5] == 0x01) return false; // 64:ff9b:1::/48 local-use NAT64
        if (bytes.length == 16 && first == 0x01 && second == 0x00
                && third == 0x00 && fourth == 0x00
                && allZeroRange(bytes, 4, 8)) return false; // 100::/64 discard-only
        if (Arrays.equals(Arrays.copyOf(bytes, 12), new byte[]{
                0, 0, 0, 0, 0, 0, 0, 0, 0, 0, (byte) 0xff, (byte) 0xff})) return false; // IPv4 mapped
        if (allZeroPrefix(bytes, 12)) return false; // IPv4-compatible and unspecified-style prefixes
        return true;
    }

    private static boolean allZeroPrefix(byte[] bytes, int length) {
        return allZeroRange(bytes, 0, length);
    }

    private static boolean allZeroRange(byte[] bytes, int start, int end) {
        for (int i = start; i < end; i++) {
            if (bytes[i] != 0) return false;
        }
        return true;
    }
}
