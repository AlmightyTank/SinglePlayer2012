// SPDX-License-Identifier: GPL-3.0-or-later
package com.rs;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

/** Dependency-free single-player startup policy; no sockets or external lookups here. */
public final class OfflineStartup {
    private OfflineStartup() {}

    public static boolean isLoopback(SocketAddress address) {
        return address instanceof InetSocketAddress socket
                && socket.getAddress() != null && socket.getAddress().isLoopbackAddress();
    }

    public static boolean validAccountName(String name) {
        return name != null && name.matches("[a-z0-9_]{1,12}");
    }

    public static boolean localOllamaEndpoint(String value) {
        if (value == null) return false;
        try {
            URI uri = URI.create(value);
            String host = uri.getHost();
            return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
                    && uri.getUserInfo() == null && uri.getQuery() == null && uri.getFragment() == null
                    && (uri.getPort() == -1 || (uri.getPort() > 0 && uri.getPort() <= 65535))
                    && ("localhost".equalsIgnoreCase(host) || "127.0.0.1".equals(host)
                        || "[::1]".equals(host) || "::1".equals(host));
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    public static void validate(int port, String xpRate, Path cache, Path save, Path data) throws IOException {
        if (port < 1 || port > 65535) throw new IOException("Invalid local world port: " + port);
        if (xpRate != null) {
            try {
                if (!xpRate.matches("[0-9]+") || Integer.parseInt(xpRate) <= 0)
                    throw new NumberFormatException();
            } catch (NumberFormatException invalid) {
                throw new IOException("XP rate must be a positive 32-bit integer.");
            }
        }
        Path marker = cache.resolve("main_file_cache.dat2");
        if (!Files.isRegularFile(marker) || !Files.isReadable(marker) || Files.size(marker) == 0)
            throw new IOException("Missing, empty or unreadable game cache: " + marker.toAbsolutePath());
        if (!Files.isRegularFile(data.resolve("npcs/simulated-players.json")))
            throw new IOException("Missing server data: " + data.toAbsolutePath());
        Path actualCache = cache.toRealPath();
        Path requestedSave = save.toAbsolutePath().normalize();
        // Resolve existing ancestors before creating directories, including symlinks.
        Path ancestor = requestedSave;
        while (ancestor != null && !Files.exists(ancestor)) ancestor = ancestor.getParent();
        if (ancestor == null) throw new IOException("Save directory has no accessible parent.");
        Path resolvedSave = ancestor.toRealPath().resolve(ancestor.relativize(requestedSave)).normalize();
        if (resolvedSave.startsWith(actualCache) || actualCache.startsWith(resolvedSave))
            throw new IOException("Cache and save directories must not overlap.");
        Files.createDirectories(requestedSave);
        if (!Files.isDirectory(requestedSave))
            throw new IOException("Save path is not a directory: " + requestedSave);
        // ACL inspection can report false under a Windows restricted token even
        // when creating files is permitted. Verify the operation saves require.
        Path probe = Files.createTempFile(requestedSave, ".startup-", ".probe");
        Files.delete(probe);
    }
}
