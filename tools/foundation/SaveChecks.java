// SPDX-License-Identifier: GPL-3.0-or-later
import com.rs.db.local.LocalFileStore;
import com.rs.db.local.LocalSaveLock;
import java.nio.file.*;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;

/** Production save regression checks using disposable directories and child JVMs. */
public final class SaveChecks {
    static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    static Process child(String operation, Path root) throws Exception {
        String java = Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java").toString();
        return new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"),
                System.getProperty("save.check.source"), operation, root.toString())
                .inheritIO().start();
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 2) {
            Path root = Path.of(args[1]);
            if (args[0].equals("denied")) {
                try (var unexpected = LocalSaveLock.acquire(root)) {
                    throw new AssertionError("Second process acquired an active world's save directory");
                } catch (java.io.IOException expected) { return; }
            }
            try (var lock = LocalSaveLock.acquire(root)) {
                if (args[0].equals("crash")) Runtime.getRuntime().halt(0);
            }
            return;
        }
        Path root = Files.createTempDirectory("sp2012-save-regression-");
        com.rs.lib.file.JsonFileManager.setGSON(new com.google.gson.GsonBuilder().create());
        System.setProperty("darkan.singlePlayer", "true");
        System.setProperty("darkan.save.path", root.resolve("world-a").toString());
        System.setProperty("darkan.data.path", root.resolve("data").toString());
        Files.createDirectory(root.resolve("world-a"));
        Files.createDirectory(root.resolve("world-b"));
        try {
            LocalFileStore.writeAtomic("players/fixture.json", "{\"xp\":12345}");
            String original = LocalFileStore.read("players/fixture.json");
            for (String invalid : new String[]{"{", "null", "[] trailing", "{\"xp\":NaN}", "42"}) {
                try {
                    LocalFileStore.writeAtomic("players/fixture.json", invalid);
                    throw new AssertionError("Invalid replacement was accepted: " + invalid);
                } catch (Exception expected) {
                    check(expected instanceof java.io.IOException, "Unexpected replacement failure: " + expected);
                }
                check(original.equals(LocalFileStore.read("players/fixture.json")), "Existing save changed");
                try {
                    LocalFileStore.writeAtomic("players/new.json", invalid);
                    throw new AssertionError("Invalid new save was accepted");
                } catch (Exception expected) {
                    check(expected instanceof java.io.IOException, "Unexpected new-save failure: " + expected);
                }
                check(Files.notExists(root.resolve("world-a/players/new.json")), "Invalid new save created");
            }
            LocalFileStore.writeAtomic("players/fixture.json", "{\"xp\":23456}");
            check(LocalFileStore.read("players/fixture.json").contains("23456"), "Valid update failed");
            LocalFileStore.writeAtomic("xp-rate.txt", "25");
            check("25".equals(LocalFileStore.read("xp-rate.txt")), "Text save compatibility failed");
            try (var entries = Files.walk(root)) {
                check(entries.noneMatch(path -> path.getFileName().toString().startsWith(".save-")), "Temporary save leaked");
            }
            try (var world = LocalSaveLock.acquire(root.resolve("world-a"));
                 var independent = LocalSaveLock.acquire(root.resolve("world-b"))) {
                try (var unexpected = LocalSaveLock.acquire(root.resolve("world-a"))) {
                    throw new AssertionError("Duplicate in-process world accepted");
                } catch (java.io.IOException expected) { }
                Process denied = child("denied", root.resolve("world-a"));
                check(denied.waitFor(20, TimeUnit.SECONDS) && denied.exitValue() == 0, "Cross-process lock failed");
            }
            Process crash = child("crash", root.resolve("world-a"));
            check(crash.waitFor(20, TimeUnit.SECONDS) && crash.exitValue() == 0, "Crash fixture failed");
            try (var recovered = LocalSaveLock.acquire(root.resolve("world-a"))) {
                check(LocalFileStore.read("players/fixture.json").contains("23456"), "Lock recovery changed saves");
            }
            System.out.println("PASS: JSON replacement preservation, text saves, temp cleanup, world isolation, process exclusion and crash lock recovery");
        } finally {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }
}
