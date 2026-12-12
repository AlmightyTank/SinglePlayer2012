// SPDX-License-Identifier: GPL-3.0-or-later
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.rs.Settings;
import com.rs.db.local.LocalFileStore;
import com.rs.engine.bot.BotIdentity;
import com.rs.engine.bot.BotIdentityRegistry;
import com.rs.engine.bot.BotOwnershipStore;
import com.rs.engine.bot.BotProgressMigration;
import com.rs.game.model.entity.player.Equipment;
import com.rs.game.model.item.ItemsContainer;
import com.rs.lib.file.JsonFileManager;
import com.rs.lib.game.Item;
import com.rs.lib.json.DateAdapter;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Two-JVM restart round trip on a disposable save root: the first process
 * persists identity, containers and legacy-keyed progress; the second reloads
 * them, hydrates the containers and folds progress onto the canonical botId.
 */
public final class BotRestartRoundTrip {

    static final String PROGRESS_FILE = "bot-progress-probe.json";
    static final String BOT = "Restart Bot";
    static final String LEGACY_BOT = "Legacy Only";

    static void check(boolean ok, String what) {
        if (!ok)
            throw new AssertionError(what);
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0) {
            child(args[0]);
            return;
        }
        Path root = Files.createTempDirectory("bot-restart-");
        String classpath = System.getProperty("java.class.path");
        String data = Paths.get(System.getProperty("user.dir"), "darkan-world-server", "data").toString();
        for (String mode : new String[]{"write", "read"}) {
            List<String> command = new ArrayList<>(List.of(
                    Paths.get(System.getProperty("java.home"), "bin", "java").toString(),
                    "-cp", classpath,
                    "-Ddarkan.singlePlayer=true",
                    "-Ddarkan.save.path=" + root,
                    "-Ddarkan.data.path=" + data,
                    BotRestartRoundTrip.class.getName(), mode));
            Process process = new ProcessBuilder(command).inheritIO().start();
            int exit = process.waitFor();
            if (exit != 0)
                throw new AssertionError("round trip " + mode + " process exited " + exit + " (save root " + root + ")");
        }
        System.out.println("BotRestartRoundTrip PASS (save root " + root + ")");
    }

    static void child(String mode) throws Exception {
        JsonFileManager.setGSON(new GsonBuilder().registerTypeAdapter(Date.class, new DateAdapter()).create());
        Settings.loadConfig();
        if (mode.equals("write"))
            write();
        else if (mode.equals("read"))
            read();
        else
            throw new IllegalArgumentException("unknown mode " + mode);
    }

    static void write() {
        BotIdentityRegistry registry = BotIdentityRegistry.instance();
        BotIdentity identity = registry.register(BOT, false);
        BotIdentity legacy = registry.register(LEGACY_BOT, false);
        BotIdentityRegistry.save();

        Item[] inventory = new Item[28];
        inventory[0] = new Item(995, 1500);
        inventory[1] = new Item(4151, 1);
        Item[] equipment = new Item[Equipment.SIZE];
        equipment[Equipment.WEAPON] = new Item(4151, 1);
        BotOwnershipStore.capture(identity.botId, inventory, equipment);
        BotOwnershipStore.save();

        JsonObject progress = new JsonObject();
        progress.add("restart bot", entry("{\"0\":5000.0,\"1\":4000.0,\"2\":0.0}", 5, 2));
        progress.add(identity.botId, entry("{\"0\":4000.0,\"1\":6000.0}", 3, 2));
        progress.add("legacy only", entry("{\"5\":1234.0}", 2, 2));
        LocalFileStore.writeAtomic(PROGRESS_FILE, progress.toString());
        System.out.println("wrote botId=" + identity.botId + " legacyBotId=" + legacy.botId);
    }

    static JsonObject entry(String xp, long actions, int statGeneration) {
        JsonObject entry = new JsonObject();
        entry.add("xp", JsonParser.parseString(xp).getAsJsonObject());
        entry.addProperty("actions", actions);
        entry.addProperty("statGeneration", statGeneration);
        return entry;
    }

    static void read() {
        BotIdentityRegistry registry = BotIdentityRegistry.instance();
        BotIdentity identity = registry.find(BOT);
        check(identity != null, "identity reloads by display name");
        BotIdentity legacy = registry.find(LEGACY_BOT);
        check(legacy != null, "second identity reloads");

        ItemsContainer<Item> inventory = new ItemsContainer<>(28, false);
        Equipment equipment = new Equipment();
        check(BotOwnershipStore.restore(identity.botId, inventory, equipment), "ownership reloads for the bot id");
        check(inventory.get(0) != null && inventory.get(0).getId() == 995 && inventory.get(0).getAmount() == 1500,
                "coins survive the restart");
        check(inventory.get(1) != null && inventory.get(1).getId() == 4151 && inventory.get(1).getAmount() == 1,
                "inventory item survives the restart");
        check(equipment.getItem(Equipment.WEAPON) != null && equipment.getItem(Equipment.WEAPON).getId() == 4151,
                "equipment survives the restart");
        check(BotOwnershipStore.instance().get(identity.botId).revision == 1, "revision persists");

        String stored = LocalFileStore.read(PROGRESS_FILE);
        String migrated = BotProgressMigration.migrate(stored, registry);
        JsonObject progress = JsonParser.parseString(migrated).getAsJsonObject();
        check(!progress.has("restart bot"), "legacy name key is removed");
        check(!progress.has("legacy only"), "second legacy name key is removed");
        JsonObject merged = progress.getAsJsonObject(identity.botId);
        check(merged != null, "canonical botId entry exists");
        JsonObject xp = merged.getAsJsonObject("xp");
        check(xp.get("0").getAsDouble() == 5000.0, "higher legacy xp wins");
        check(xp.get("1").getAsDouble() == 6000.0, "higher canonical xp is kept");
        check(xp.get("2").getAsDouble() == 0.0, "xp present only on the legacy key is preserved");
        check(merged.get("actions").getAsLong() == 5, "higher action count wins");
        check(merged.get("statGeneration").getAsInt() == 2, "stat generation is kept");
        JsonObject moved = progress.getAsJsonObject(legacy.botId);
        check(moved != null && moved.getAsJsonObject("xp").get("5").getAsDouble() == 1234.0,
                "legacy-only entry moves under its botId");
        check(migrated.equals(BotProgressMigration.migrate(migrated, registry)), "migration is idempotent");
    }
}
