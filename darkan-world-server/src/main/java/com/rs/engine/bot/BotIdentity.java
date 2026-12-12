package com.rs.engine.bot;

import com.rs.lib.util.Utils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Durable, opaque bot identity. The display name is mutable; the botId is not. */
public final class BotIdentity {

	public enum Status { CREATED, INACTIVE, ACTIVE, RETIRING, RETIRED, QUARANTINED }

	public int schemaVersion = 1;
	public String botId;
	public int worldId;
	public String name;
	public String normalizedName;
	public Status status = Status.CREATED;
	public int generation;
	public List<String> aliases = new ArrayList<>();
	public long createdAt;

	public BotIdentity() {}

	public static String normalize(String displayName) {
		if (displayName == null || displayName.isBlank())
			throw new IllegalArgumentException("bot display name is blank");
		return Utils.formatPlayerNameForProtocol(displayName.trim());
	}

	public static String botIdFor(int worldId, String normalizedName) {
		return UUID.nameUUIDFromBytes(("bot:" + worldId + ":" + normalizedName).getBytes(StandardCharsets.UTF_8)).toString();
	}
}
