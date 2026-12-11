// SPDX-License-Identifier: GPL-3.0-or-later
// Read-only diagnostic for v0.1C: native quest registration and data-reference inventory.
// Registration evidence only. REGISTERED is never PASS or PLAYABLE.
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.rs.cache.Cache;
import com.rs.cache.Index;
import com.rs.cache.loaders.ItemDefinitions;
import com.rs.cache.loaders.NPCDefinitions;
import com.rs.cache.loaders.ObjectDefinitions;
import com.rs.engine.quest.Quest;
import com.rs.engine.quest.QuestHandler;
import com.rs.engine.quest.QuestOutline;
import com.rs.engine.quest.data.QuestDefinitions;
import com.rs.engine.quest.data.QuestInformation;
import com.rs.engine.quest.data.QuestInformationParser;
import com.rs.utils.ClassScanner;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class NativeInventory {

    static final String REGISTERED = "REGISTERED_UNVERIFIED";
    static final String NOT_IN_CACHE = "NOT_IN_CACHE";
    static final String NO_HANDLER = "NO_HANDLER";
    static final String UNREGISTERED = "UNREGISTERED_NO_HANDLER";
    static final String DEFECT = "DEFECT_DUPLICATE";

    static String status(boolean duplicate, boolean cacheRegistered, boolean hasHandler) {
        if (duplicate) return DEFECT;
        if (cacheRegistered && hasHandler) return REGISTERED;
        if (!cacheRegistered && !hasHandler) return UNREGISTERED;
        if (!cacheRegistered) return NOT_IN_CACHE;
        return NO_HANDLER;
    }

    static <T> Set<T> duplicates(List<T> values) {
        Set<T> seen = new HashSet<>(), dup = new TreeSet<>(Comparator.comparing(Object::toString));
        for (T v : values) if (!seen.add(v)) dup.add(v);
        return dup;
    }

    static void collectNumbers(JsonElement element, Set<String> fields, Set<Integer> out, int[] total) {
        if (element == null) return;
        if (element.isJsonObject()) {
            for (Map.Entry<String, JsonElement> e : element.getAsJsonObject().entrySet()) {
                JsonElement v = e.getValue();
                if (fields.contains(e.getKey()) && v.isJsonPrimitive() && v.getAsJsonPrimitive().isNumber()) {
                    out.add(v.getAsInt());
                    total[0]++;
                } else
                    collectNumbers(v, fields, out, total);
            }
        } else if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) collectNumbers(child, fields, out, total);
        }
    }

    // Returns the first cycle found as "a -> b -> a", or null for a DAG.
    static String findCycle(Map<Integer, Set<Integer>> graph) {
        Map<Integer, Integer> state = new HashMap<>(); // 1 = visiting, 2 = done
        List<Integer> path = new ArrayList<>();
        for (Integer root : new TreeSet<>(graph.keySet())) {
            if (state.containsKey(root)) continue;
            if (!visit(root, graph, state, path)) continue;
            return join(path, " -> ");
        }
        return null;
    }

    private static boolean visit(int node, Map<Integer, Set<Integer>> graph, Map<Integer, Integer> state, List<Integer> path) {
        state.put(node, 1);
        path.add(node);
        for (int next : new TreeSet<>(graph.getOrDefault(node, Set.of()))) {
            int s = state.getOrDefault(next, 0);
            if (s == 1) {
                path.add(next);
                int from = path.indexOf(next);
                path.subList(0, from).clear();
                return true;
            }
            if (s == 0 && visit(next, graph, state, path)) return true;
        }
        path.remove(path.size() - 1);
        state.put(node, 2);
        return false;
    }

    static String join(List<?> values, String separator) {
        return values.stream().map(String::valueOf).collect(Collectors.joining(separator));
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 1 && args[0].equals("--self-test")) {
            selfTest();
            System.out.println("NativeInventory self-test PASS");
            return;
        }
        Map<String, String> opts = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            if (!args[i].startsWith("--") || i + 1 >= args.length) usage();
            opts.put(args[i], args[++i]);
        }
        String cachePath = required(opts, "--cache");
        if (!cachePath.endsWith("/") && !cachePath.endsWith("\\")) cachePath += "/";
        Path cache = Paths.get(cachePath);
        Path data = Paths.get(required(opts, "--data"));
        Path out = Paths.get(required(opts, "--out"));
        if (!Files.isDirectory(cache)) throw new IOException("cache directory not found: " + cache);
        if (!Files.isDirectory(data)) throw new IOException("data directory not found: " + data);

        // Store concatenates the path and file name verbatim, so the separator is required.
        Cache.init(cachePath);
        QuestDefinitions.init();
        Quest.values();
        QuestInformationParser.init();
        QuestDefinitions.QUESTS.size();

        StringBuilder md = new StringBuilder();
        md.append("# v0.1C native runtime inventory\n\n");
        md.append("Read-only evidence. `").append(REGISTERED).append("` means the cache has a quest definition and a handler class is registered; it is **not** PASS or PLAYABLE. Runtime playthrough evidence remains outstanding.\n\n");
        md.append("- Cache: `").append(cache.toAbsolutePath()).append("`\n");
        md.append("- Data: `").append(data.toAbsolutePath()).append("`\n");
        md.append("- Cache identity: ").append(cacheIdentity()).append("\n\n");

        List<String> findings = new ArrayList<>();
        appendQuestSection(md, findings);
        appendDataSection(md, data, findings);
        appendFindings(md, findings);

        Files.createDirectories(out.toAbsolutePath().getParent());
        Files.writeString(out, md.toString(), StandardCharsets.UTF_8);
        System.out.println("NativeInventory wrote " + out.toAbsolutePath());
        System.out.println("Findings: " + findings.size());
    }

    private static void appendQuestSection(StringBuilder md, List<String> findings) throws Exception {
        Field slotField = Quest.class.getDeclaredField("slotId");
        slotField.setAccessible(true);
        List<Quest> quests = new ArrayList<>(List.of(Quest.values()));
        quests.sort(Comparator.comparingInt(Quest::getId));

        List<Integer> ids = new ArrayList<>(), slots = new ArrayList<>();
        Map<Quest, List<String>> handlerClasses = new LinkedHashMap<>();
        for (Class<?> c : ClassScanner.getClassesWithAnnotation("com.rs", QuestHandler.class)) {
            QuestHandler annotation = c.getAnnotation(QuestHandler.class);
            if (annotation == null) continue;
            handlerClasses.computeIfAbsent(annotation.quest(), k -> new ArrayList<>()).add(c.getName());
            if (!QuestOutline.class.isAssignableFrom(c))
                findings.add("QuestHandler class does not extend QuestOutline: " + c.getName());
        }

        Map<Integer, Set<Integer>> graph = new TreeMap<>();
        for (Quest q : quests) {
            ids.add(q.getId());
            slots.add(slotField.getInt(q));
            QuestDefinitions defs = q.getDefs();
            QuestInformation info = defs == null ? null : defs.getExtraInfo();
            if (info == null) continue;
            Set<Integer> edges = new TreeSet<>();
            for (Quest pre : info.getPreReqs()) edges.add(pre.getId());
            graph.put(q.getId(), edges);
        }
        Set<Integer> duplicateIds = duplicates(ids);
        Set<Integer> duplicateSlots = duplicates(slots);
        if (!duplicateIds.isEmpty()) findings.add("Duplicate Quest ids: " + duplicateIds);
        if (!duplicateSlots.isEmpty()) findings.add("Duplicate Quest slot ids: " + duplicateSlots);

        md.append("## Quest registry (").append(quests.size()).append(" ids)\n\n");
        md.append("| Id | Slot | Quest | Status | Handler | Prereqs | Skill reqs | QP |\n");
        md.append("|---|---|---|---|---|---|---|---|\n");
        for (Quest q : quests) {
            int slot = slotField.getInt(q);
            QuestDefinitions defs = q.getDefs();
            QuestInformation info = defs == null ? null : defs.getExtraInfo();
            boolean cacheRegistered = info != null;
            boolean hasHandler = q.isImplemented();
            List<String> classes = handlerClasses.getOrDefault(q, List.of());
            boolean duplicate = duplicateIds.contains(q.getId()) || duplicateSlots.contains(slot) || classes.size() > 1;
            String prereqs = "-";
            String skills = "-";
            String qp = "-";
            if (info != null) {
                prereqs = info.getPreReqs().isEmpty() ? "-" : info.getPreReqs().stream()
                        .sorted(Comparator.comparingInt(Quest::getId))
                        .map(p -> String.valueOf(p.getId())).collect(Collectors.joining(", "));
                skills = info.getPreReqSkillReqs().isEmpty() ? "-" : info.getPreReqSkillReqs().entrySet().stream()
                        .sorted(Map.Entry.comparingByKey()).map(e -> e.getKey() + ":" + e.getValue())
                        .collect(Collectors.joining(", "));
                qp = String.valueOf(info.getQpReq());
            }
            md.append("| ").append(q.getId()).append(" | ").append(slot).append(" | ").append(q.name())
              .append(" | ").append(status(duplicate, cacheRegistered, hasHandler))
              .append(" | ").append(classes.size()).append(" | ").append(prereqs)
              .append(" | ").append(skills).append(" | ").append(qp).append(" |\n");
            if (classes.size() > 1) findings.add("Multiple QuestHandler classes for " + q.name() + ": " + classes);
            if (!cacheRegistered) findings.add("Quest not registered in authorized cache: " + q.name() + " (id " + q.getId() + ")");
            else if (!hasHandler) findings.add("Quest has cache definition but no handler: " + q.name());
            if (info != null) for (Quest pre : info.getPreReqs()) {
                QuestDefinitions preDefs = pre.getDefs();
                if (preDefs == null || preDefs.getExtraInfo() == null)
                    findings.add("Prerequisite not registered in cache: " + q.name() + " -> " + pre.name());
            }
        }
        md.append("\n");
        String cycle = findCycle(graph);
        if (cycle != null) findings.add("Prerequisite cycle: " + cycle);
        md.append("Prerequisite graph: ").append(cycle == null ? "acyclic across " + graph.size() + " registered quests" : "CYCLE " + cycle).append(".\n\n");
    }

    private static void appendDataSection(StringBuilder md, Path data, List<String> findings) throws IOException {
        md.append("## Data reference scan\n\n");
        md.append("Fields scanned: shop `id`/`currency`, spawn `itemId`, spawn `npcId`, drop `id`, object spawn `objectId`.\n\n");
        md.append("| Group | Files | References | Distinct | Missing |\n|---|---|---|---|---|\n");
        scanGroup(md, findings, "shop items", data.resolve("items/shops"), Set.of("id", "currency"), RefType.ITEM);
        scanGroup(md, findings, "item spawns", data.resolve("items/spawns"), Set.of("itemId"), RefType.ITEM);
        scanGroup(md, findings, "npc spawns", data.resolve("npcs/spawns"), Set.of("npcId"), RefType.NPC);
        scanGroup(md, findings, "drop items", data.resolve("npcs/drops"), Set.of("id"), RefType.ITEM);
        scanGroup(md, findings, "object spawns", data.resolve("map/objectspawns"), Set.of("objectId"), RefType.OBJECT);
        md.append("\n");
    }

    enum RefType { ITEM, NPC, OBJECT }

    private static void scanGroup(StringBuilder md, List<String> findings, String name, Path dir,
                                  Set<String> fields, RefType type) throws IOException {
        if (!Files.isDirectory(dir)) {
            findings.add("Data group missing: " + name + " at " + dir);
            md.append("| ").append(name).append(" | 0 | 0 | 0 | directory missing |\n");
            return;
        }
        List<Path> files;
        try (Stream<Path> walk = Files.walk(dir)) {
            files = walk.filter(p -> p.toString().endsWith(".json")).sorted().toList();
        }
        Set<Integer> refs = new TreeSet<>();
        int[] total = {0};
        for (Path file : files) {
            try {
                JsonElement root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
                collectNumbers(root, fields, refs, total);
            } catch (Exception e) {
                findings.add("Unreadable JSON in " + name + ": " + file + " (" + e.getMessage() + ")");
            }
        }
        Set<Integer> missing = refs.stream().filter(id -> !exists(type, id)).collect(Collectors.toCollection(TreeSet::new));
        md.append("| ").append(name).append(" | ").append(files.size()).append(" | ").append(total[0])
          .append(" | ").append(refs.size()).append(" | ").append(missing.size()).append(" |\n");
        if (!missing.isEmpty())
            findings.add("Missing " + type.name().toLowerCase() + " references in " + name + ": " + limited(missing));
    }

    private static boolean exists(RefType type, int id) {
        try {
            return switch (type) {
                case ITEM -> ItemDefinitions.getDefs(id) != null;
                case NPC -> NPCDefinitions.getDefs(id) != null;
                case OBJECT -> ObjectDefinitions.getDefs(id) != null;
            };
        } catch (Throwable t) {
            return false;
        }
    }

    private static String limited(Set<Integer> ids) {
        List<Integer> list = new ArrayList<>(ids);
        return ids.size() <= 20 ? ids.toString() : list.subList(0, 20) + " ... (" + ids.size() + " total)";
    }

    private static String cacheIdentity() {
        Index[] indices = Cache.STORE.getIndices();
        StringBuilder identity = new StringBuilder();
        for (Index index : indices) {
            if (index == null) continue;
            if (identity.length() > 0) identity.append(", ");
            identity.append(index.getId()).append("=").append(index.getLastArchiveId())
                    .append("/").append(index.getValidArchivesCount());
        }
        return "`" + identity + "` (index=lastArchiveId/validArchives)";
    }

    private static void appendFindings(StringBuilder md, List<String> findings) {
        md.append("## Findings\n\n");
        if (findings.isEmpty()) {
            md.append("None.\n");
        } else {
            for (String finding : findings) md.append("- ").append(finding).append("\n");
        }
        md.append("\nNo quest is certified by this report. Playability, drop tables, shops and quest routes require runtime evidence.\n");
    }

    private static void selfTest() throws Exception {
        List<Integer> ids = new ArrayList<>(List.of(6, 51, 51, 7));
        if (!duplicates(ids).equals(Set.of(51))) throw new AssertionError("duplicate detection");
        Map<Integer, Set<Integer>> dag = Map.of(1, Set.of(2), 2, Set.of(3), 3, Set.of());
        if (findCycle(dag) != null) throw new AssertionError("false cycle");
        Map<Integer, Set<Integer>> cyclic = Map.of(1, Set.of(2), 2, Set.of(1));
        if (findCycle(cyclic) == null) throw new AssertionError("cycle not detected");
        JsonElement sample = JsonParser.parseString("{\"currency\":995,\"items\":[{\"item\":{\"id\":1169,\"amount\":10}}],\"name\":\"x\"}");
        Set<Integer> refs = new TreeSet<>();
        collectNumbers(sample, Set.of("id", "currency"), refs, new int[1]);
        if (!refs.equals(Set.of(995, 1169))) throw new AssertionError("json reference extraction: " + refs);
        if (!status(false, true, true).equals(REGISTERED)) throw new AssertionError("registered status");
        if (!status(false, false, true).equals(NOT_IN_CACHE)) throw new AssertionError("cache status");
        if (!status(false, true, false).equals(NO_HANDLER)) throw new AssertionError("handler status");
        if (!status(true, true, true).equals(DEFECT)) throw new AssertionError("defect status");
    }

    private static String required(Map<String, String> opts, String key) {
        String value = opts.get(key);
        if (value == null) usage();
        return value;
    }

    private static void usage() {
        System.err.println("Usage: NativeInventory --self-test | --cache <dir> --data <dir> --out <report.md>");
        System.exit(2);
    }
}
