// SPDX-License-Identifier: GPL-3.0-or-later
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.rs.engine.bot.BotIdentity;
import com.rs.engine.bot.BotIdentityRegistry;

public final class BotIdentityChecks {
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

    static String identityJson(int world, String name, String botId, String... aliases) {
        JsonObject identity = new JsonObject();
        identity.addProperty("schemaVersion", 1);
        identity.addProperty("botId", botId);
        identity.addProperty("worldId", world);
        identity.addProperty("name", name);
        identity.addProperty("normalizedName", BotIdentity.normalize(name));
        identity.addProperty("status", BotIdentity.Status.ACTIVE.name());
        identity.addProperty("generation", 1);
        JsonArray aliasArray = new JsonArray();
        for (String alias : aliases)
            aliasArray.add(alias);
        identity.add("aliases", aliasArray);
        identity.addProperty("createdAt", 1L);
        return identity.toString();
    }

    static String registryJson(int world, String... identities) {
        JsonObject stored = new JsonObject();
        stored.addProperty("schemaVersion", 1);
        stored.addProperty("worldId", world);
        JsonArray array = new JsonArray();
        for (String identity : identities)
            array.add(com.google.gson.JsonParser.parseString(identity));
        stored.add("identities", array);
        return stored.toString();
    }

    public static void main(String[] args) {
        int world = 3;
        String normalized = BotIdentity.normalize("Zed Bot");

        check(normalized.equals(BotIdentity.normalize("zed bot")), "normalization is case-insensitive");
        check(normalized.equals(BotIdentity.normalize("  Zed Bot  ")), "normalization trims surrounding space");
        rejected(() -> BotIdentity.normalize("   "), "blank name");

        String id = BotIdentity.botIdFor(world, normalized);
        check(id.equals(BotIdentity.botIdFor(world, BotIdentity.normalize("ZED BOT"))), "bot id is deterministic");
        check(!id.equals(BotIdentity.botIdFor(world + 1, normalized)), "bot id is scoped to the world");

        BotIdentityRegistry registry = BotIdentityRegistry.fromJson(registryJson(world), world);
        BotIdentity first = registry.register("Zed Bot", false);
        check(first.botId.equals(id), "register derives the deterministic bot id");
        check(first.status == BotIdentity.Status.ACTIVE, "new identity is active");
        check(first.generation == 1, "first registration starts generation 1");

        BotIdentity resumed = registry.register("ZED BOT", false);
        check(resumed.botId.equals(id), "restart with different case keeps one identity");
        check(resumed.generation == 2, "repeat registration advances the generation");

        BotIdentity other = registry.register("Other Bot", false);
        check(!other.botId.equals(id), "distinct names get distinct ids");
        check(other.generation == 1, "distinct name starts at generation 1");

        BotIdentity quarantined = registry.register("Human One", true);
        check(quarantined.status == BotIdentity.Status.QUARANTINED, "human conflict quarantines");
        check(quarantined.generation == 0, "quarantine does not advance generation");
        check(registry.register("Human One", true).status == BotIdentity.Status.QUARANTINED, "quarantine is sticky while the conflict remains");

        String json = registry.toJson();
        BotIdentityRegistry reloaded = BotIdentityRegistry.fromJson(json, world);
        BotIdentity afterRestart = reloaded.register("zed bot", false);
        check(afterRestart.botId.equals(id), "round trip preserves the bot id");
        check(afterRestart.generation == 3, "round trip preserves the generation");

        rejected(() -> BotIdentityRegistry.fromJson(json, world + 1), "world mismatch");
        com.google.gson.JsonObject wrongSchema = com.google.gson.JsonParser.parseString(json).getAsJsonObject();
        wrongSchema.addProperty("schemaVersion", 2);
        rejected(() -> BotIdentityRegistry.fromJson(wrongSchema.toString(), world), "unsupported schema");
        rejected(() -> BotIdentityRegistry.fromJson(registryJson(world,
                identityJson(world, "Zed Bot", id),
                identityJson(world, "zed bot", id)), world), "duplicate name");
        rejected(() -> BotIdentityRegistry.fromJson(registryJson(world,
                identityJson(world, "Zed Bot", id),
                identityJson(world, "Other Bot", BotIdentity.botIdFor(world, BotIdentity.normalize("Other Bot")), BotIdentity.normalize("Zed Bot"))), world), "duplicate alias");
        rejected(() -> BotIdentityRegistry.fromJson(registryJson(world,
                identityJson(world, "Zed Bot", BotIdentity.botIdFor(world, BotIdentity.normalize("Other Bot")))), world), "id/name mismatch");

        System.out.println("BotIdentityChecks PASS (" + checks + " checks)");
    }
}
