// SPDX-License-Identifier: GPL-3.0-or-later
import com.rs.OfflineStartup;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.*;
import java.util.Comparator;

public final class StartupChecks {
    interface Checked { void run() throws IOException; }
    static void check(boolean ok) { if (!ok) throw new AssertionError("startup fixture failed"); }
    static void denied(Checked action) throws IOException {
        try { action.run(); } catch (IOException expected) { return; }
        throw new AssertionError("expected startup rejection");
    }
    public static void main(String[] args) throws IOException {
        check(OfflineStartup.isLoopback(new InetSocketAddress(InetAddress.getByAddress(new byte[]{127,0,0,1}), 1)));
        byte[] ipv6 = new byte[16]; ipv6[15] = 1;
        check(OfflineStartup.isLoopback(new InetSocketAddress(InetAddress.getByAddress(ipv6), 1)));
        check(!OfflineStartup.isLoopback(new InetSocketAddress(InetAddress.getByAddress(new byte[]{0,0,0,0}), 1)));
        check(!OfflineStartup.isLoopback(new InetSocketAddress(InetAddress.getByAddress(new byte[]{(byte)192,0,2,1}), 1)));
        check(!OfflineStartup.isLoopback(InetSocketAddress.createUnresolved("localhost", 1)));
        check(!OfflineStartup.isLoopback(null));
        for (String valid : new String[]{"root","player_1","a12345678901"}) check(OfflineStartup.validAccountName(valid));
        for (String invalid : new String[]{"","../root","a/b","a\\b","UPPER","a123456789012"}) check(!OfflineStartup.validAccountName(invalid));
        for (String valid : new String[]{"http://localhost:11434","http://127.0.0.1:11434","http://[::1]:11434"}) check(OfflineStartup.localOllamaEndpoint(valid));
        for (String invalid : new String[]{"http://127.example.com","http://localhost.example.com","http://user@localhost","http://localhost:0","http://localhost:99999","https://example.com","file:///localhost","http://localhost?q=x"}) check(!OfflineStartup.localOllamaEndpoint(invalid));
        Path root = args.length == 0 ? Files.createTempDirectory("sp2012-startup-")
                : Files.createTempDirectory(Path.of(args[0]), "sp2012-startup-");
        try {
            Path cache = Files.createDirectory(root.resolve("cache")), data = Files.createDirectory(root.resolve("data"));
            Path saves = root.resolve("saves");
            Files.createDirectories(data.resolve("npcs"));
            Files.writeString(data.resolve("npcs/simulated-players.json"), "{}");
            denied(() -> OfflineStartup.validate(43595,null,cache,saves,data));
            check(!Files.exists(saves));
            Path marker = Files.createFile(cache.resolve("main_file_cache.dat2"));
            denied(() -> OfflineStartup.validate(43595,null,cache,saves,data));
            Files.writeString(marker,"synthetic marker, not a game cache");
            denied(() -> OfflineStartup.validate(0,null,cache,saves,data));
            denied(() -> OfflineStartup.validate(65536,null,cache,saves,data));
            denied(() -> OfflineStartup.validate(43595,"2147483648",cache,saves,data));
            denied(() -> OfflineStartup.validate(43595,"000",cache,saves,data));
            denied(() -> OfflineStartup.validate(43595,"-1",cache,saves,data));
            denied(() -> OfflineStartup.validate(43595,null,cache,cache.resolve("saves"),data));
            denied(() -> OfflineStartup.validate(43595,null,cache,root,data));
            check(!Files.exists(saves));
            OfflineStartup.validate(43595,"25",cache,saves,data);
            Path existing = Files.writeString(saves.resolve("existing.json"),"original");
            OfflineStartup.validate(43595,null,cache,saves,data);
            check(Files.readString(existing).equals("original"));
            try (var contents = Files.list(saves)) { check(contents.count() == 1); }
        } finally {
            try (var walk = Files.walk(root)) {
                for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
        System.out.println("PASS: loopback address policy, local endpoints, account names, startup paths and invalid settings");
    }
}
