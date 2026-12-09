// SPDX-License-Identifier: GPL-3.0-or-later
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

/** Cache-free contract fixtures, not the Darkan runtime or a production ledger. */
public final class FoundationChecks {
    record Actor(String world, String id) {}
    record Asset(Actor owner, String compartment, String item) {}
    record Intent(Actor actor, long generation, String actionId, String capability) {}
    enum Result { ACCEPTED, REJECTED, RUNNING, COMMITTED, CANCELLED, UNKNOWN }
    record Outcome(Result result, String receiptId) {}
    interface NativeActionPort {
        Outcome start(Intent intent);
        Outcome poll(Intent intent);
        Outcome cancel(Intent intent);
    }
    enum Point { BEFORE_COMMIT, AFTER_COMMIT_BEFORE_ACK }
    interface Faults { void hit(Point point); }
    static final class Injected extends RuntimeException {}
    static Faults failAt(Point target) { return p -> { if (p == target) throw new Injected(); }; }
    static final Faults NO_FAULT = p -> {};

    static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
    static void equal(Object expected, Object actual) { check(Objects.equals(expected, actual), "expected=" + expected + " actual=" + actual); }
    static void expect(Class<? extends Throwable> kind, Runnable work) {
        try { work.run(); } catch (Throwable e) {
            if (kind.isInstance(e)) return;
            throw new AssertionError("unexpected exception", e);
        }
        throw new AssertionError("expected " + kind.getSimpleName());
    }
    static final class Fixture implements AutoCloseable {
        final Random random;
        final Path root;
        long tick;
        Fixture(long seed) throws IOException { random = new Random(seed); root = Files.createTempDirectory("sp2012-fixture-"); }
        Path world(String id) throws IOException {
            check(id.matches("[A-Za-z0-9_-]+"), "invalid world ID");
            return Files.createDirectories(root.resolve(id));
        }
        void advance(long ticks) { check(ticks >= 0, "negative ticks"); tick = Math.addExact(tick, ticks); }
        public void close() throws IOException {
            try (var walk = Files.walk(root)) {
                for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }
    static Map<String, Long> totals(Map<Asset, Long> holdings) {
        Map<String, Long> sums = new TreeMap<>();
        holdings.forEach((asset, count) -> {
            check(count >= 0, "negative holding");
            sums.merge(asset.owner().world() + ":" + asset.item(), count, Math::addExact);
        });
        return sums;
    }
    static void conserved(Map<Asset, Long> before, Map<Asset, Long> after, Map<String, Long> sourcesMinusSinks) {
        Map<String, Long> expected = new TreeMap<>(totals(before));
        sourcesMinusSinks.forEach((key, delta) -> expected.merge(key, delta, Math::addExact));
        Map<String, Long> actual = totals(after);
        expected.values().removeIf(n -> n == 0);
        actual.values().removeIf(n -> n == 0);
        equal(expected, actual);
    }
    record Transfer(Asset from, Asset to, long quantity) {}
    /** In-memory committed-event double; deliberately does not model disk force or native mutation. */
    static final class LedgerDouble {
        final Map<Asset, Long> holdings;
        final Map<String, Transfer> committed = new LinkedHashMap<>();
        LedgerDouble(Map<Asset, Long> opening) { holdings = new HashMap<>(opening); totals(holdings); }
        void transfer(String id, Transfer t, Faults faults) {
            if (committed.containsKey(id)) { equal(committed.get(id), t); return; }
            check(t.quantity() > 0 && !t.from().equals(t.to()), "invalid transfer");
            equal(t.from().owner().world(), t.to().owner().world());
            equal(t.from().item(), t.to().item());
            long debit = Math.subtractExact(holdings.getOrDefault(t.from(), 0L), t.quantity());
            check(debit >= 0, "insufficient assets");
            long credit = Math.addExact(holdings.getOrDefault(t.to(), 0L), t.quantity());
            faults.hit(Point.BEFORE_COMMIT);
            holdings.put(t.from(), debit); holdings.put(t.to(), credit); committed.put(id, t);
            faults.hit(Point.AFTER_COMMIT_BEFORE_ACK);
        }
        LedgerDouble replay(Map<Asset, Long> opening) {
            LedgerDouble restored = new LedgerDouble(opening);
            committed.forEach((id, transfer) -> restored.transfer(id, transfer, NO_FAULT));
            return restored;
        }
    }
    static final class ActionDouble implements NativeActionPort {
        final Map<Intent, Outcome> outcomes = new HashMap<>();
        final Map<Actor, Intent> active = new HashMap<>();
        final long generation;
        ActionDouble(long generation) { this.generation = generation; }
        public Outcome start(Intent i) {
            if (i.generation() != generation || !i.capability().equals("fixture-transfer")) return new Outcome(Result.REJECTED, "");
            if (outcomes.containsKey(i)) return outcomes.get(i);
            if (active.containsKey(i.actor())) return new Outcome(Result.REJECTED, "");
            active.put(i.actor(), i); Outcome o = new Outcome(Result.ACCEPTED, ""); outcomes.put(i, o); return o;
        }
        public Outcome poll(Intent i) { return outcomes.getOrDefault(i, new Outcome(Result.UNKNOWN, "")); }
        public Outcome cancel(Intent i) {
            if (!i.equals(active.get(i.actor()))) return poll(i);
            active.remove(i.actor()); Outcome o = new Outcome(Result.CANCELLED, ""); outcomes.put(i, o); return o;
        }
        Outcome complete(Intent i) {
            if (!i.equals(active.get(i.actor()))) return poll(i);
            active.remove(i.actor()); Outcome o = new Outcome(Result.COMMITTED, i.actionId() + ":1"); outcomes.put(i, o); return o;
        }
    }
    static void selfTest() throws IOException {
        Path cleanup;
        try (Fixture a = new Fixture(11); Fixture b = new Fixture(11)) {
            cleanup = a.root; equal(a.random.nextLong(), b.random.nextLong()); a.advance(50); equal(50L, a.tick);
            Path one = a.world("one"), two = a.world("two"); Files.writeString(one.resolve("save.json"), "fixture");
            check(!Files.exists(two.resolve("save.json")), "world leak");
            expect(AssertionError.class, () -> { try { a.world("../escape"); } catch (IOException e) { throw new RuntimeException(e); } });
        }
        check(!Files.exists(cleanup), "fixture not removed");
        Actor buyer = new Actor("one", "buyer"), seller = new Actor("one", "seller");
        Asset cash = new Asset(buyer, "inventory", "995"), escrow = new Asset(buyer, "escrow", "995"), proceeds = new Asset(seller, "claim", "995");
        Map<Asset, Long> opening = Map.of(cash, 1200L); LedgerDouble ledger = new LedgerDouble(opening);
        Transfer reserve = new Transfer(cash, escrow, 1200);
        expect(Injected.class, () -> ledger.transfer("reserve", reserve, failAt(Point.BEFORE_COMMIT)));
        equal(opening, ledger.holdings);
        expect(Injected.class, () -> ledger.transfer("reserve", reserve, failAt(Point.AFTER_COMMIT_BEFORE_ACK)));
        ledger.transfer("reserve", reserve, NO_FAULT);
        equal(1200L, ledger.holdings.get(escrow));
        expect(AssertionError.class, () -> ledger.transfer("reserve", new Transfer(cash, escrow, 1), NO_FAULT));
        ledger.transfer("fill", new Transfer(escrow, proceeds, 400), NO_FAULT);
        ledger.transfer("refund", new Transfer(escrow, cash, 800), NO_FAULT);
        conserved(opening, ledger.holdings, Map.of()); equal(ledger.holdings, ledger.replay(opening).holdings);
        expect(AssertionError.class, () -> conserved(opening, Map.of(cash, 1201L), Map.of()));
        expect(AssertionError.class, () -> ledger.transfer("overspend", new Transfer(cash, escrow, 801), NO_FAULT));
        expect(AssertionError.class, () -> ledger.transfer("cross", new Transfer(cash, new Asset(new Actor("two", "buyer"), "inventory", "995"), 1), NO_FAULT));
        expect(ArithmeticException.class, () -> totals(Map.of(cash, Long.MAX_VALUE, escrow, 1L)));
        conserved(opening, Map.of(cash, 1201L), Map.of("one:995", 1L));
        ActionDouble port = new ActionDouble(7); Intent first = new Intent(buyer, 7, "a", "fixture-transfer"), second = new Intent(buyer, 7, "b", "fixture-transfer");
        equal(Result.ACCEPTED, port.start(first).result()); equal(Result.REJECTED, port.start(second).result());
        equal(Result.CANCELLED, port.cancel(first).result()); equal(Result.CANCELLED, port.complete(first).result());
        equal(Result.REJECTED, port.start(new Intent(buyer, 6, "stale", "fixture-transfer")).result());
        equal(Result.ACCEPTED, port.start(second).result()); equal(port.complete(second), port.cancel(second));
        equal(port.poll(second), port.start(second));
        System.out.println("PASS: deterministic fixture, isolated temporary worlds, conservation, overflow, fault/replay and action-double contracts");
    }
    static void uniqueRows(String text, String regex, int expected, String label) {
        var matcher = Pattern.compile(regex, Pattern.MULTILINE).matcher(text); Set<String> ids = new HashSet<>(); int rows = 0;
        while (matcher.find()) { rows++; check(ids.add(matcher.group(1)), "duplicate " + label + ": " + matcher.group(1)); }
        check(rows == expected, label + " count " + rows + " != " + expected);
    }
    static void repository(Path root) throws IOException {
        Path docs = root.resolve("docs/enhanced-edition");
        try (var paths = Files.list(docs)) {
            for (Path path : paths.filter(p -> p.toString().endsWith(".md")).toList()) {
                String content = Files.readString(path);
                var links = Pattern.compile("\\]\\(([^):#\\s]+\\.md)(?:#[^)]*)?\\)").matcher(content);
                while (links.find()) check(Files.isRegularFile(path.getParent().resolve(links.group(1)).normalize()), "broken link in " + path + ": " + links.group(1));
            }
        }
        uniqueRows(Files.readString(docs.resolve("v0.0E-native-source-inventory.md")), "^\\| [A-Z][A-Z0-9_]+ \\| (\\d+) / \\d+ \\| (?:I|P|U|U-N) \\|", 193, "quest ID");
        uniqueRows(Files.readString(docs.resolve("v0.0E-native-acceptance.md")), "^\\| (NCQ-\\d+) \\|", 43, "native fixture");
        uniqueRows(Files.readString(docs.resolve("v0.0C-acceptance.md")), "^\\| (BQ-\\d+) \\|", 37, "bot fixture");
        uniqueRows(Files.readString(docs.resolve("v0.0D-acceptance.md")), "^\\| (PEQ-\\d+) \\|", 44, "persistence fixture");
        uniqueRows(Files.readString(docs.resolve("roadmap.md")), "^\\| (v\\d+\\.\\d+[A-Z]?) \\|", 34, "milestone");
        for (String project : List.of("darkan-world-server", "darkan-client")) {
            String wrapper = Files.readString(root.resolve(project + "/gradle/wrapper/gradle-wrapper.properties"));
            check(wrapper.contains("gradle-8.14.3-bin.zip"), "wrapper pin changed: " + project);
        }
        String mps = Files.readString(docs.resolve("v0.0B-master-product-specification.md"));
        check(mps.contains("Original content is not a v1.0 requirement"), "native-first scope missing");
        System.out.println("PASS: repository documentation links, catalog IDs, roadmap and wrapper pins");
    }
    public static void main(String[] args) throws IOException {
        if (args.length == 1 && args[0].equals("--self-test")) { selfTest(); return; }
        if (args.length == 2 && args[0].equals("--repo")) { selfTest(); repository(Path.of(args[1])); return; }
        throw new IllegalArgumentException("Usage: FoundationChecks.java --self-test | --repo <root>");
    }
}
