package com.rs.engine.bot;

import java.util.ArrayList;
import java.util.List;

/** Durable ownership snapshot for one bot: the native containers it owns. */
public final class BotOwnership {

	public static final int SCHEMA = 1;

	public int schemaVersion = SCHEMA;
	public int worldId;
	public String botId;
	public int revision;
	public List<Stack> inventory = new ArrayList<>();
	public List<Stack> equipment = new ArrayList<>();

	public static final class Stack {
		public int slot;
		public int id;
		public int amount;

		public Stack() {}

		public Stack(int slot, int id, int amount) {
			this.slot = slot;
			this.id = id;
			this.amount = amount;
		}
	}
}
