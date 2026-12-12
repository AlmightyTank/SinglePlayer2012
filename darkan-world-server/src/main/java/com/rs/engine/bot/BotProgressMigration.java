package com.rs.engine.bot;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Folds legacy display-name progress keys into the canonical botId introduced in
 * v0.2A. Where both keys exist the higher recorded value wins, so no saved
 * progression is silently dropped.
 */
public final class BotProgressMigration {

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private BotProgressMigration() {
	}

	/** Returns the migrated JSON, or the same instance when nothing needed moving. */
	public static String migrate(String json, BotIdentityRegistry registry) {
		if (json == null || json.isBlank())
			return json;
		JsonObject progress = JsonParser.parseString(json).getAsJsonObject();
		List<String> keys = new ArrayList<>(progress.keySet());
		boolean changed = false;
		for (String key : keys) {
			BotIdentity identity = registry.find(key);
			if (identity == null || identity.botId.equals(key))
				continue;
			JsonElement legacy = progress.get(key);
			if (legacy == null || !legacy.isJsonObject())
				continue; // malformed entries stay untouched rather than being guessed at
			JsonElement canonical = progress.get(identity.botId);
			if (canonical == null || !canonical.isJsonObject())
				progress.add(identity.botId, legacy);
			else
				merge(legacy.getAsJsonObject(), canonical.getAsJsonObject());
			progress.remove(key);
			changed = true;
		}
		return changed ? GSON.toJson(progress) : json;
	}

	private static void merge(JsonObject legacy, JsonObject canonical) {
		JsonElement legacyXp = legacy.get("xp");
		if (legacyXp != null && legacyXp.isJsonObject()) {
			JsonElement canonicalXp = canonical.get("xp");
			if (canonicalXp == null || !canonicalXp.isJsonObject()) {
				canonical.add("xp", legacyXp);
			} else {
				JsonObject target = canonicalXp.getAsJsonObject();
				for (Map.Entry<String, JsonElement> skill : legacyXp.getAsJsonObject().entrySet()) {
					JsonElement current = target.get(skill.getKey());
					if (current == null || skill.getValue().getAsDouble() > current.getAsDouble())
						target.add(skill.getKey(), skill.getValue());
				}
			}
		}
		raise(canonical, legacy, "actions");
		raise(canonical, legacy, "statGeneration");
	}

	private static void raise(JsonObject canonical, JsonObject legacy, String field) {
		JsonElement incoming = legacy.get(field);
		if (incoming == null)
			return;
		JsonElement current = canonical.get(field);
		if (current == null || incoming.getAsLong() > current.getAsLong())
			canonical.add(field, incoming);
	}
}
