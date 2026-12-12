// SPDX-License-Identifier: GPL-3.0-or-later
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.rs.engine.bot.BotOwnership;
import com.rs.engine.bot.BotOwnershipStore;
import com.rs.game.model.entity.player.Equipment;
import com.rs.game.model.item.ItemsContainer;
import com.rs.lib.game.Item;

import java.util.List;

public final class BotOwnershipChecks {
    interface Action { void run(); }

    static int checks;

    static void check(boolean ok, String what) {
        if (!ok)
            throw new AssertionError(what);
        checks++;
    }

    static void rejected(Action action, String what) {
        try {
            action.run();
        } catch (IllegalStateException | IllegalArgumentException expected) {
            checks++;
            return;
        }
        throw new AssertionError("expected rejection: " + what);
    }

    static JsonObject stack(int slot, int id, int amount) {
        JsonObject stack = new JsonObject();
        stack.addProperty("slot", slot);
        stack.addProperty("id", id);
        stack.addProperty("amount", amount);
        return stack;
    }

    static JsonObject record(int world, String botId, int revision, JsonArray inventory, JsonArray equipment) {
        JsonObject record = new JsonObject();
        record.addProperty("schemaVersion", 1);
        record.addProperty("worldId", world);
        record.addProperty("botId", botId);
        record.addProperty("revision", revision);
        record.add("inventory", inventory);
        record.add("equipment", equipment);
        return record;
    }

    static JsonObject record(int world, String botId, int revision) {
        return record(world, botId, revision, new JsonArray(), new JsonArray());
    }

    static String file(int world, JsonObject... records) {
        JsonObject stored = new JsonObject();
        stored.addProperty("schemaVersion", 1);
        stored.addProperty("worldId", world);
        JsonArray bots = new JsonArray();
        for (JsonObject record : records)
            bots.add(record);
        stored.add("bots", bots);
        return stored.toString();
    }

    static JsonArray inventoryWith(JsonObject... stacks) {
        JsonArray inventory = new JsonArray();
        for (JsonObject stack : stacks)
            inventory.add(stack);
        return inventory;
    }

    public static void main(String[] args) {
        int world = 3;
        String botId = "0ecfb91e-1c2d-3470-ba58-3564f60e39da";

        JsonArray inventory = inventoryWith(stack(0, 995, 1500), stack(1, 4151, 1));
        JsonArray equipment = inventoryWith(stack(Equipment.WEAPON, 4151, 1));
        BotOwnershipStore store = BotOwnershipStore.fromJson(file(world, record(world, botId, 7, inventory, equipment)), world);
        BotOwnershipStore reloaded = BotOwnershipStore.fromJson(store.toJson(), world);
        String json = reloaded.toJson();
        check(json.contains(botId), "round trip keeps the bot id");
        check(json.contains("\"amount\": 1500"), "round trip keeps coin amount");
        check(json.contains("\"revision\": 7"), "round trip keeps the revision");
        check(BotOwnershipStore.fromJson(json, world).toJson().equals(json), "serialization is stable across reloads");

        JsonObject empty = JsonParser.parseString(
                BotOwnershipStore.fromJson(file(world, record(world, botId, 0)), world).toJson()).getAsJsonObject();
        check(empty.getAsJsonArray("bots").size() == 1, "empty containers are preserved");

        rejected(() -> BotOwnershipStore.fromJson(file(world, record(world + 1, botId, 0)), world), "world mismatch");
        rejected(() -> BotOwnershipStore.fromJson(file(world, record(world, botId, 0, inventoryWith(stack(0, 995, 0)), new JsonArray())), world),
                "zero amount");
        rejected(() -> BotOwnershipStore.fromJson(file(world, record(world, botId, 0, inventoryWith(stack(0, 995, -5)), new JsonArray())), world),
                "negative amount");
        rejected(() -> BotOwnershipStore.fromJson(file(world, record(world, botId, 0, inventoryWith(stack(-1, 995, 5)), new JsonArray())), world),
                "negative slot");
        rejected(() -> BotOwnershipStore.fromJson(file(world, record(world, botId, 0, inventoryWith(stack(0, -1, 5)), new JsonArray())), world),
                "negative item id");
        rejected(() -> BotOwnershipStore.fromJson(file(world, record(world, botId, 0,
                inventoryWith(stack(0, 995, 5), stack(0, 4151, 1)), new JsonArray())), world), "duplicate inventory slot");
        rejected(() -> BotOwnershipStore.fromJson(file(world, record(world, botId, 0, new JsonArray(),
                inventoryWith(stack(4, 4151, 1), stack(4, 4151, 2)))), world), "duplicate equipment slot");
        rejected(() -> BotOwnershipStore.fromJson(file(world, record(world, botId, 0), record(world, botId, 1)), world), "duplicate bot id");
        rejected(() -> BotOwnershipStore.fromJson(file(world, record(world, botId, -1)), world), "negative revision");

        JsonObject wrongSchema = JsonParser.parseString(file(world, record(world, botId, 0))).getAsJsonObject();
        wrongSchema.addProperty("schemaVersion", 2);
        rejected(() -> BotOwnershipStore.fromJson(wrongSchema.toString(), world), "unsupported schema");

        check(BotOwnership.SCHEMA == 1, "schema version is pinned");

        BotOwnership record = BotOwnershipStore.fromJson(
                file(world, record(world, botId, 7, inventory, equipment)), world).get(botId);
        ItemsContainer<Item> inv = new ItemsContainer<>(28, false);
        Equipment eq = new Equipment();
        BotOwnershipStore.apply(record, inv, eq);
        check(inv.get(0) != null && inv.get(0).getId() == 995 && inv.get(0).getAmount() == 1500, "inventory coins hydrate");
        check(inv.get(1) != null && inv.get(1).getId() == 4151, "inventory weapon hydrates");
        check(eq.getItem(Equipment.WEAPON) != null && eq.getItem(Equipment.WEAPON).getId() == 4151, "equipment hydrates");
        List<BotOwnership.Stack> invSnapshot = BotOwnershipStore.snapshot(inv.getItemsCopy());
        check(invSnapshot.size() == 2, "inventory snapshot skips empty slots");
        check(invSnapshot.get(1).slot == 1 && invSnapshot.get(1).amount == 1, "snapshot keeps slot and amount");

        System.out.println("BotOwnershipChecks PASS (" + checks + " checks)");
    }
}
