package net.coreprotect.fabric.model;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

public enum ActionType {
	BLOCK_BREAK(0, "-block", false, true),
	BLOCK_PLACE(1, "+block", true, true),
	BLOCK_INTERACT(2, "click", false, false),
	CONTAINER_REMOVE(3, "-container", false, true),
	CONTAINER_ADD(4, "+container", true, true),
	ENTITY_KILL(5, "kill", false, true),
	ENTITY_INTERACT(6, "entity", false, false),
	SIGN_EDIT(7, "sign", true, true),
	CHAT(8, "chat", false, false),
	COMMAND(9, "command", false, false),
	SESSION_JOIN(10, "+session", true, false),
	SESSION_QUIT(11, "-session", false, false),
	ITEM_DROP(12, "-item", false, false),
	ITEM_PICKUP(13, "+item", true, false),
	BLOCK_EXPLODE(14, "explode", false, true),
	BLOCK_BURN(15, "burn", false, true),
	BLOCK_FLOW(16, "flow", false, true),
	BLOCK_DECAY(17, "decay", false, true),
	BLOCK_FALL(18, "fall", false, true),
	BLOCK_PISTON(19, "piston", false, true);

	private final int id;
	private final String token;
	private final boolean positive;
	private final boolean rollbackable;

	private static final ActionType[] BY_ID = new ActionType[values().length];

	static {
		for (ActionType type : values()) {
			BY_ID[type.id] = type;
		}
	}

	ActionType(int id, String token, boolean positive, boolean rollbackable) {
		this.id = id;
		this.token = token;
		this.positive = positive;
		this.rollbackable = rollbackable;
	}

	public int getId() {
		return id;
	}

	public String getToken() {
		return token;
	}

	public boolean isPositive() {
		return positive;
	}

	public boolean isRollbackable() {
		return rollbackable;
	}

	public boolean isBlockChange() {
		return switch (this) {
			case BLOCK_BREAK, BLOCK_PLACE, BLOCK_EXPLODE, BLOCK_BURN, BLOCK_FLOW, BLOCK_DECAY, BLOCK_FALL, BLOCK_PISTON, SIGN_EDIT -> true;
			default -> false;
		};
	}

	public boolean isContainerChange() {
		return this == CONTAINER_ADD || this == CONTAINER_REMOVE;
	}

	public static ActionType fromId(int id) {
		if (id >= 0 && id < BY_ID.length) {
			return BY_ID[id];
		}
		return BLOCK_BREAK;
	}

	public static Set<ActionType> parseFilterToken(String raw) {
		String key = raw.trim().toLowerCase(Locale.ROOT);
		EnumSet<ActionType> set = EnumSet.noneOf(ActionType.class);
		switch (key) {
			case "block", "blocks" -> {
				set.add(BLOCK_BREAK);
				set.add(BLOCK_PLACE);
				set.add(BLOCK_EXPLODE);
				set.add(BLOCK_BURN);
				set.add(BLOCK_FLOW);
				set.add(BLOCK_DECAY);
				set.add(BLOCK_FALL);
				set.add(BLOCK_PISTON);
			}
			case "+block", "place", "placed" -> set.add(BLOCK_PLACE);
			case "-block", "break", "broken", "mine" -> {
				set.add(BLOCK_BREAK);
				set.add(BLOCK_EXPLODE);
				set.add(BLOCK_BURN);
			}
			case "click", "interact", "interaction" -> {
				set.add(BLOCK_INTERACT);
				set.add(ENTITY_INTERACT);
			}
			case "container", "containers", "chest" -> {
				set.add(CONTAINER_ADD);
				set.add(CONTAINER_REMOVE);
			}
			case "+container", "deposit", "add" -> set.add(CONTAINER_ADD);
			case "-container", "withdraw", "remove" -> set.add(CONTAINER_REMOVE);
			case "kill", "kills", "entity", "mob" -> set.add(ENTITY_KILL);
			case "entity-interact", "frame", "stand" -> set.add(ENTITY_INTERACT);
			case "sign", "signs" -> set.add(SIGN_EDIT);
			case "chat", "message" -> set.add(CHAT);
			case "command", "commands", "cmd" -> set.add(COMMAND);
			case "session", "sessions", "login" -> {
				set.add(SESSION_JOIN);
				set.add(SESSION_QUIT);
			}
			case "+session", "join" -> set.add(SESSION_JOIN);
			case "-session", "quit", "leave" -> set.add(SESSION_QUIT);
			case "item", "items" -> {
				set.add(ITEM_DROP);
				set.add(ITEM_PICKUP);
			}
			case "-item", "drop", "drops" -> set.add(ITEM_DROP);
			case "+item", "pickup", "pickups" -> set.add(ITEM_PICKUP);
			case "explode", "explosion", "tnt" -> set.add(BLOCK_EXPLODE);
			case "burn", "fire" -> set.add(BLOCK_BURN);
			case "flow", "liquid", "water", "lava" -> set.add(BLOCK_FLOW);
			case "decay", "leaves" -> set.add(BLOCK_DECAY);
			case "fall", "gravity" -> set.add(BLOCK_FALL);
			case "piston", "pistons" -> set.add(BLOCK_PISTON);
			default -> {
				for (ActionType type : values()) {
					if (type.token.equalsIgnoreCase(key) || type.name().equalsIgnoreCase(key)) {
						set.add(type);
					}
				}
			}
		}
		return set;
	}
}
