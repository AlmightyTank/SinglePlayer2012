// SPDX-License-Identifier: GPL-3.0-or-later
import com.rs.Loader;
import com.rs.db.local.LocalFileStore;
import com.rs.lib.io.InputStream;
import com.rs.lib.net.Decoder;
import com.rs.net.LoopbackServer;
import java.net.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Real production transport and file-store fixtures. No game cache or real characters. */
public final class NetworkChecks {
    static final AtomicInteger received = new AtomicInteger();
    public static final class ProbeDecoder extends Decoder {
        @Override public int decode(InputStream input) {
            while (input.getRemaining() > 0) received.addAndGet(input.readUnsignedByte());
            return input.getOffset();
        }
    }
    static void check(boolean value, String detail) {
        if (!value) throw new AssertionError(detail);
    }
    interface Checked { void run() throws Exception; }
    static void denied(Checked action) throws Exception {
        try { action.run(); } catch (Exception expected) { return; }
        throw new AssertionError("Expected rejection");
    }
    static boolean refused(InetAddress address, int port) throws Exception {
        try (Socket socket = new Socket(Proxy.NO_PROXY)) {
            try { socket.connect(new InetSocketAddress(address, port), 750); }
            catch (ConnectException expected) { return true; }
            catch (SocketTimeoutException blocked) { return false; }
            throw new AssertionError("Connection unexpectedly succeeded: " + address);
        }
    }
    public static void main(String[] args) throws Exception {
        com.rs.lib.file.JsonFileManager.setGSON(new com.google.gson.GsonBuilder().create());
        System.setProperty("darkan.singlePlayer", "true");
        Path root = Files.createTempDirectory("sp2012-network-");
        System.setProperty("darkan.save.path", root.toString());
        try {
            LocalFileStore.writeAtomic("players/fixture.json", "{\"username\":\"fixture\"}");
            LocalFileStore.validateJsonRecords();
            String before = LocalFileStore.read("players/fixture.json");
            denied(() -> LocalFileStore.file("../escape.json"));
            Path corrupt = root.resolve("players/corrupt.json");
            Files.writeString(corrupt, "{");
            denied(LocalFileStore::validateJsonRecords);
            denied(() -> LocalFileStore.writeAtomic("players/corrupt.json", "{}"));
            check(Files.readString(corrupt).equals("{"), "corrupt bytes replaced");
            Files.delete(corrupt);
            LocalFileStore.validateJsonRecords();
            check(LocalFileStore.read("players/fixture.json").equals(before), "existing fixture modified");
            int port;
            try (LoopbackServer server = new LoopbackServer(0, ProbeDecoder::new)) {
                InetSocketAddress bound = server.localAddress();
                check(bound.getAddress().getHostAddress().equals("127.0.0.1"), "listener not IPv4 loopback");
                port = bound.getPort();
                System.setProperty("darkan.world.port", Integer.toString(port));
                check(Loader.getPort(1) == port && Loader.getPort(Loader.JS5_SOURCE_WORLD) == port, "client port mismatch");
                try (Socket local = Loader.openLocalSocket()) {
                    local.getOutputStream().write(new byte[]{1,2,3});
                    local.getOutputStream().flush();
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
                    while (received.get() != 6 && System.nanoTime() < deadline) Thread.sleep(10);
                    check(received.get() == 6, "local production decoder did not receive data");
                }
                denied(() -> { try (LoopbackServer duplicate = new LoopbackServer(port, ProbeDecoder::new)) {
                    throw new AssertionError("occupied port accepted");
                } });
                int checked = 0, explicitRefusals = 0, timeouts = 0;
                for (NetworkInterface nic : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                    if (!nic.isUp() || nic.isLoopback()) continue;
                    for (InetAddress address : Collections.list(nic.getInetAddresses())) {
                        if (!(address instanceof Inet4Address) || address.isLoopbackAddress() || address.isAnyLocalAddress()) continue;
                        if (refused(address, port)) explicitRefusals++; else timeouts++;
                        checked++;
                    }
                }
                check(checked > 0, "No non-loopback IPv4 interface available; refusal test unverified");
                System.out.println("PASS: bound=" + bound + "; local decoder transfer; client port; occupied port; non-loopback addresses=" + checked + ", explicit refusals=" + explicitRefusals + ", timeouts=" + timeouts);
            }
            check(refused(InetAddress.getByAddress(new byte[]{127,0,0,1}), port), "Closed loopback listener did not explicitly refuse");
            com.rs.engine.thread.AsyncTaskExecutor.initExecutors();
            com.rs.engine.thread.AsyncTaskExecutor.schedule(() -> { throw new AssertionError("Delayed task ran during shutdown"); }, 100000);
            com.rs.engine.thread.WorldThread.quiesceForShutdown();
            com.rs.engine.thread.AsyncTaskExecutor.quiesceForShutdown();
            check(com.rs.engine.thread.AsyncTaskExecutor.getWorldThreadExecutor().isTerminated(), "world executor did not terminate");
            System.out.println("PASS: delayed background work cancelled; executors terminated");
            System.out.println("PASS: listener closed; malformed JSON rejected/preserved; traversal denied; existing fixture preserved");
        } finally {
            try (var walk = Files.walk(root)) {
                for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }
}
