package com.rs.engine.bot;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.rs.Settings;
import com.rs.db.local.LocalAccountStore;
import com.rs.db.local.LocalFileStore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * World-scoped identity registry. One canonical botId per normalized name, with
 * status and generation persisted atomically through LocalFileStore.
 */
public final class BotIdentityRegistry {

	public static final String FILE = "bot-identities.json";
	private static final int SCHEMA = 1;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static BotIdentityRegistry instance;

	private final int worldId;
	private final Map<String, BotIdentity> byId = new TreeMap<>();
	private final Map<String, BotIdentity> byKey = new HashMap<>();

	private BotIdentityRegistry(int worldId) {
		this.worldId = worldId;
	}

	static final class Stored {
		int schemaVersion = SCHEMA;
		int worldId;
		List<BotIdentity> identities = new ArrayList<>();
	}

	public static synchronized BotIdentityRegistry instance() {
		if (instance == null)
			instance = load(Settings.getConfig().getWorldInfo().number());
		return instance;
	}

	static BotIdentityRegistry load(int worldId) {
		String json = LocalFileStore.read(FILE);
		if (json == null)
			return new BotIdentityRegistry(worldId);
		return fromJson(json, worldId);
	}

	public static BotIdentityRegistry fromJson(String json, int expectedWorldId) {
		Stored stored = GSON.fromJson(json, Stored.class);
		if (stored == null)
			throw new IllegalStateException("bot identity file is empty");
		if (stored.schemaVersion != SCHEMA)
			throw new IllegalStateException("unsupported bot identity schema " + stored.schemaVersion);
		if (stored.worldId != expectedWorldId)
			throw new IllegalStateException("bot identity world mismatch: file " + stored.worldId + ", expected " + expectedWorldId);
		BotIdentityRegistry registry = new BotIdentityRegistry(expectedWorldId);
		for (BotIdentity identity : stored.identities)
			registry.index(identity);
		return registry;
	}

	private void index(BotIdentity identity) {
		if (identity == null || identity.botId == null || identity.normalizedName == null)
			throw new IllegalStateException("incomplete bot identity record");
		if (identity.schemaVersion != SCHEMA)
			throw new IllegalStateException("unsupported bot identity schema " + identity.schemaVersion);
		if (identity.worldId != worldId)
			throw new IllegalStateException("bot identity world mismatch for " + identity.botId);
		if (!identity.normalizedName.equals(BotIdentity.normalize(identity.name)))
			throw new IllegalStateException("bot identity name out of canonical form: " + identity.name);
		if (!identity.botId.equals(BotIdentity.botIdFor(worldId, identity.normalizedName)))
			throw new IllegalStateException("bot identity id/name mismatch: " + identity.botId);
		if (byId.putIfAbsent(identity.botId, identity) != null)
			throw new IllegalStateException("duplicate botId " + identity.botId);
		Set<String> keys = new HashSet<>();
		keys.add(identity.normalizedName);
		for (String alias : identity.aliases)
			keys.add(alias);
		for (String key : keys) {
			BotIdentity previous = byKey.putIfAbsent(key, identity);
			if (previous != null)
				throw new IllegalStateException("duplicate bot identity name/alias: " + key);
		}
	}

	/** Resolves a display name or legacy alias to its identity, or null when unknown. */
	public BotIdentity find(String nameOrAlias) {
		if (nameOrAlias == null || nameOrAlias.isBlank())
			return null;
		return byKey.get(BotIdentity.normalize(nameOrAlias));
	}

	public BotIdentity register(String displayName, boolean humanConflict) {
		String normalized = BotIdentity.normalize(displayName);
		String botId = BotIdentity.botIdFor(worldId, normalized);
		BotIdentity identity = byId.get(botId);
		if (identity == null) {
			identity = new BotIdentity();
			identity.botId = botId;
			identity.worldId = worldId;
			identity.name = displayName.trim();
			identity.normalizedName = normalized;
			identity.createdAt = System.currentTimeMillis();
			index(identity);
		}
		identity.name = displayName.trim();
		if (humanConflict) {
			identity.status = BotIdentity.Status.QUARANTINED;
			return identity;
		}
		identity.status = BotIdentity.Status.ACTIVE;
		identity.generation++;
		return identity;
	}

	public static BotIdentity register(String displayName) {
		return instance().register(displayName, LocalAccountStore.find(displayName) != null);
	}

	public static synchronized void save() {
		LocalFileStore.writeAtomic(FILE, instance().toJson());
	}

	public String toJson() {
		Stored stored = new Stored();
		stored.worldId = worldId;
		stored.identities.addAll(byId.values());
		return GSON.toJson(stored);
	}
}
