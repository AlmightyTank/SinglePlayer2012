package com.rs.engine.bot;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.rs.Settings;
import com.rs.db.local.LocalFileStore;
import com.rs.game.model.entity.player.Equipment;
import com.rs.game.model.entity.player.Player;
import com.rs.game.model.item.ItemsContainer;
import com.rs.lib.game.Item;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Persists the native containers a bot owns (inventory and equipment, coins
 * included as item 995) keyed by the durable botId from {@link BotIdentityRegistry}.
 */
public final class BotOwnershipStore {

	public static final String FILE = "bot-ownership.json";
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static BotOwnershipStore instance;

	private final int worldId;
	private final Map<String, BotOwnership> byBotId = new TreeMap<>();

	private BotOwnershipStore(int worldId) {
		this.worldId = worldId;
	}

	static final class Stored {
		int schemaVersion = BotOwnership.SCHEMA;
		int worldId;
		List<BotOwnership> bots = new ArrayList<>();
	}

	public static synchronized BotOwnershipStore instance() {
		if (instance == null)
			instance = load(Settings.getConfig().getWorldInfo().number());
		return instance;
	}

	static BotOwnershipStore load(int worldId) {
		String json = LocalFileStore.read(FILE);
		return json == null ? new BotOwnershipStore(worldId) : fromJson(json, worldId);
	}

	public static BotOwnershipStore fromJson(String json, int expectedWorldId) {
		Stored stored = GSON.fromJson(json, Stored.class);
		if (stored == null)
			throw new IllegalStateException("bot ownership file is empty");
		if (stored.schemaVersion != BotOwnership.SCHEMA)
			throw new IllegalStateException("unsupported bot ownership schema " + stored.schemaVersion);
		if (stored.worldId != expectedWorldId)
			throw new IllegalStateException("bot ownership world mismatch: file " + stored.worldId + ", expected " + expectedWorldId);
		BotOwnershipStore store = new BotOwnershipStore(expectedWorldId);
		for (BotOwnership record : stored.bots)
			store.index(record);
		return store;
	}

	private void index(BotOwnership record) {
		if (record == null || record.botId == null)
			throw new IllegalStateException("incomplete bot ownership record");
		if (record.schemaVersion != BotOwnership.SCHEMA)
			throw new IllegalStateException("unsupported bot ownership schema " + record.schemaVersion);
		if (record.worldId != worldId)
			throw new IllegalStateException("bot ownership world mismatch for " + record.botId);
		if (record.revision < 0)
			throw new IllegalStateException("negative bot ownership revision for " + record.botId);
		validate(record.inventory, "inventory");
		validate(record.equipment, "equipment");
		if (byBotId.putIfAbsent(record.botId, record) != null)
			throw new IllegalStateException("duplicate bot ownership record " + record.botId);
	}

	private static void validate(List<BotOwnership.Stack> stacks, String compartment) {
		Set<Integer> slots = new HashSet<>();
		for (BotOwnership.Stack stack : stacks) {
			if (stack == null || stack.slot < 0 || stack.id < 0 || stack.amount <= 0)
				throw new IllegalStateException("invalid " + compartment + " stack in bot ownership");
			if (!slots.add(stack.slot))
				throw new IllegalStateException("duplicate " + compartment + " slot " + stack.slot);
		}
	}

	public static void capture(String botId, Player player) {
		instance().captureBot(botId, player.getInventory().getItems().getItemsCopy(), player.getEquipment().getItemsCopy());
	}

	public static void capture(String botId, Item[] inventory, Item[] equipment) {
		instance().captureBot(botId, inventory, equipment);
	}

	public BotOwnership get(String botId) {
		return byBotId.get(botId);
	}

	private void captureBot(String botId, Item[] inventory, Item[] equipment) {
		BotOwnership record = byBotId.get(botId);
		if (record == null) {
			record = new BotOwnership();
			record.botId = botId;
			record.worldId = worldId;
			byBotId.put(botId, record);
		}
		record.revision++;
		record.inventory = snapshot(inventory);
		record.equipment = snapshot(equipment);
	}

	public static List<BotOwnership.Stack> snapshot(Item[] items) {
		List<BotOwnership.Stack> stacks = new ArrayList<>();
		for (int slot = 0; slot < items.length; slot++) {
			Item item = items[slot];
			if (item != null && item.getId() >= 0 && item.getAmount() > 0)
				stacks.add(new BotOwnership.Stack(slot, item.getId(), item.getAmount()));
		}
		return stacks;
	}

	/** Applies a committed snapshot, returning false when the bot has none yet. */
	public static boolean restore(String botId, Player player) {
		if (!restore(botId, player.getInventory().getItems(), player.getEquipment()))
			return false;
		player.getInventory().refresh();
		return true;
	}

	public static boolean restore(String botId, ItemsContainer<Item> inventory, Equipment equipment) {
		BotOwnership record = instance().get(botId);
		if (record == null)
			return false;
		apply(record, inventory, equipment);
		return true;
	}

	/** Raw container application with no plugin triggers; used on hydrate only. */
	public static void apply(BotOwnership record, ItemsContainer<Item> inventory, Equipment equipment) {
		inventory.clear();
		for (BotOwnership.Stack stack : record.inventory)
			if (stack.slot < inventory.getSize())
				inventory.set(stack.slot, new Item(stack.id, stack.amount));
		Item[] equipped = equipment.getItemsCopy();
		for (int slot = 0; slot < equipped.length; slot++)
			equipment.setNoPluginTrigger(slot, null);
		for (BotOwnership.Stack stack : record.equipment)
			if (stack.slot < equipped.length)
				equipment.setNoPluginTrigger(stack.slot, new Item(stack.id, stack.amount));
	}

	public static synchronized void save() {
		LocalFileStore.writeAtomic(FILE, instance().toJson());
	}

	public String toJson() {
		Stored stored = new Stored();
		stored.worldId = worldId;
		stored.bots.addAll(byBotId.values());
		return GSON.toJson(stored);
	}
}
