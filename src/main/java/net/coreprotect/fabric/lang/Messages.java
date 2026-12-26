package net.coreprotect.fabric.lang;

import net.coreprotect.fabric.CoreProtectFabric;
import net.coreprotect.fabric.model.ActionType;
import net.coreprotect.fabric.model.LogEntry;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

public final class Messages {
	private static final int BRAND_COLOR = 0x31B0E6;
	private static final DateTimeFormatter EXACT_TIME_FORMAT =
			DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

	private Messages() {
	}

	public static boolean isRu() {
		return CoreProtectFabric.getConfig() == null
				|| !"en".equalsIgnoreCase(CoreProtectFabric.getConfig().language);
	}

	public static MutableComponent brand(String text) {
		return Component.literal(text).withStyle(Style.EMPTY.withColor(BRAND_COLOR));
	}

	public static MutableComponent prefix() {
		return brand("CoreProtect").append(Component.literal(" - ").withStyle(ChatFormatting.WHITE));
	}

	public static MutableComponent info(String ru, String en) {
		return prefix().append(Component.literal(isRu() ? ru : en).withStyle(ChatFormatting.WHITE));
	}

	public static MutableComponent success(String ru, String en) {
		return prefix().append(Component.literal(isRu() ? ru : en).withStyle(ChatFormatting.GREEN));
	}

	public static MutableComponent error(String ru, String en) {
		return prefix().append(Component.literal(isRu() ? ru : en).withStyle(ChatFormatting.RED));
	}

	public static MutableComponent header(String titleRu, String titleEn) {
		MutableComponent bar = Component.literal("----- ").withStyle(ChatFormatting.WHITE);
		bar.append(brand("CoreProtect"));
		bar.append(Component.literal(" " + (isRu() ? titleRu : titleEn) + " ").withStyle(ChatFormatting.WHITE));
		bar.append(Component.literal("-----").withStyle(ChatFormatting.WHITE));
		return bar;
	}

	public static MutableComponent formatEntry(LogEntry entry, boolean showCoords) {
		long now = System.currentTimeMillis() / 1000L;
		long elapsed = Math.max(0L, now - entry.time());
		String ago = formatElapsed(elapsed);
		String exactDate = EXACT_TIME_FORMAT.format(Instant.ofEpochSecond(entry.time()));

		MutableComponent line = Component.literal(ago + " ")
				.withStyle(Style.EMPTY
						.withColor(ChatFormatting.GRAY)
						.withHoverEvent(new HoverEvent.ShowText(
								Component.literal(exactDate + " | ID #" + entry.id()).withStyle(ChatFormatting.GRAY)
						)));

		String symbol = entry.action().isPositive() ? "+" : "-";
		ChatFormatting symColor = entry.action().isPositive() ? ChatFormatting.GREEN : ChatFormatting.RED;
		if (entry.action() == ActionType.BLOCK_INTERACT || entry.action() == ActionType.ENTITY_INTERACT
				|| entry.action() == ActionType.CHAT || entry.action() == ActionType.COMMAND) {
			symbol = "•";
			symColor = ChatFormatting.YELLOW;
		}
		line.append(Component.literal(symbol + " ").withStyle(symColor));

		Style bodyStyle = entry.rolledBack()
				? Style.EMPTY.withStrikethrough(true)
				: Style.EMPTY;

		line.append(Component.literal(entry.actor())
				.withStyle(bodyStyle.withColor(BRAND_COLOR)));

		line.append(Component.literal(" " + actionVerb(entry.action()) + " ")
				.withStyle(bodyStyle.withColor(ChatFormatting.WHITE)));

		if (entry.action() == ActionType.CHAT || entry.action() == ActionType.COMMAND) {
			String text = entry.extra() != null ? entry.extra() : "";
			line.append(Component.literal(text).withStyle(bodyStyle.withColor(ChatFormatting.AQUA)));
		} else if (entry.action() == ActionType.SIGN_EDIT) {
			line.append(Component.literal(entry.shortTarget()).withStyle(bodyStyle.withColor(BRAND_COLOR)));
			if (entry.extra() != null && !entry.extra().isBlank()) {
				line.append(Component.literal(": \"" + entry.extra() + "\"").withStyle(bodyStyle.withColor(ChatFormatting.YELLOW)));
			}
		} else if (entry.action() == ActionType.SESSION_JOIN || entry.action() == ActionType.SESSION_QUIT) {
			line.append(Component.literal(shortWorld(entry.world())).withStyle(bodyStyle.withColor(ChatFormatting.GRAY)));
		} else {
			if (entry.amount() > 1 || entry.action().isContainerChange()
					|| entry.action() == ActionType.ITEM_DROP || entry.action() == ActionType.ITEM_PICKUP) {
				line.append(Component.literal("x" + entry.amount() + " ").withStyle(bodyStyle.withColor(ChatFormatting.GOLD)));
			}
			MutableComponent targetComp = Component.literal(entry.shortTarget())
					.withStyle(bodyStyle.withColor(BRAND_COLOR));
			if (entry.oldNbt() != null || entry.newNbt() != null || entry.extra() != null) {
				StringBuilder hover = new StringBuilder();
				hover.append(entry.target());
				if (entry.extra() != null && !entry.extra().isBlank()) {
					hover.append("\n").append(entry.extra());
				}
				String nbt = entry.oldNbt() != null ? entry.oldNbt() : entry.newNbt();
				if (nbt != null) {
					hover.append("\nNBT: ").append(nbt.length() > 180 ? nbt.substring(0, 180) + "..." : nbt);
				}
				targetComp = targetComp.withStyle(s -> s.withHoverEvent(
						new HoverEvent.ShowText(Component.literal(hover.toString()).withStyle(ChatFormatting.GRAY))));
			}
			line.append(targetComp);
		}

		if (showCoords) {
			String coords = "(x" + entry.x() + "/y" + entry.y() + "/z" + entry.z() + "/" + shortWorld(entry.world()) + ")";
			String tpCmd = "/co tp " + entry.world() + " " + entry.x() + " " + entry.y() + " " + entry.z();
			MutableComponent coordComp = Component.literal(" " + coords).withStyle(Style.EMPTY
					.withColor(ChatFormatting.DARK_GRAY)
					.withClickEvent(new ClickEvent.RunCommand(tpCmd))
					.withHoverEvent(new HoverEvent.ShowText(
							Component.literal((isRu() ? "Нажмите для телепортации: " : "Click to teleport: ") + tpCmd)
									.withStyle(ChatFormatting.AQUA)
					)));
			line.append(coordComp);
		}

		return line;
	}

	public static MutableComponent paginationBar(int page, int totalPages, int totalEntries) {
		MutableComponent bar = Component.literal(isRu() ? "Страница " : "Page ")
				.withStyle(ChatFormatting.WHITE);
		bar.append(Component.literal(page + "/" + totalPages).withStyle(Style.EMPTY.withColor(BRAND_COLOR)));
		bar.append(Component.literal(" (" + totalEntries + ") ").withStyle(ChatFormatting.GRAY));

		if (page > 1) {
			bar.append(Component.literal(isRu() ? "[◀ Пред.] " : "[◀ Prev] ").withStyle(Style.EMPTY
					.withColor(ChatFormatting.AQUA)
					.withClickEvent(new ClickEvent.RunCommand("/co l " + (page - 1)))
					.withHoverEvent(new HoverEvent.ShowText(Component.literal("/co l " + (page - 1))))));
		}
		if (page < totalPages) {
			bar.append(Component.literal(isRu() ? "[След. ▶]" : "[Next ▶]").withStyle(Style.EMPTY
					.withColor(ChatFormatting.AQUA)
					.withClickEvent(new ClickEvent.RunCommand("/co l " + (page + 1)))
					.withHoverEvent(new HoverEvent.ShowText(Component.literal("/co l " + (page + 1))))));
		}
		return bar;
	}

	public static String actionVerb(ActionType action) {
		if (isRu()) {
			return switch (action) {
				case BLOCK_BREAK -> "сломал";
				case BLOCK_PLACE -> "поставил";
				case BLOCK_INTERACT -> "использовал";
				case CONTAINER_REMOVE -> "взял";
				case CONTAINER_ADD -> "положил";
				case ENTITY_KILL -> "убил";
				case ENTITY_INTERACT -> "взаимодействовал с";
				case SIGN_EDIT -> "написал на";
				case CHAT -> "сказал:";
				case COMMAND -> "выполнил:";
				case SESSION_JOIN -> "вошёл в игру";
				case SESSION_QUIT -> "вышел из игры";
				case ITEM_DROP -> "выбросил";
				case ITEM_PICKUP -> "подобрал";
				case BLOCK_EXPLODE -> "взорвал";
				case BLOCK_BURN -> "сжёг";
				case BLOCK_FLOW -> "смыл";
				case BLOCK_DECAY -> "опала";
				case BLOCK_FALL -> "упал";
				case BLOCK_PISTON -> "сдвинул";
			};
		}
		return switch (action) {
			case BLOCK_BREAK -> "broke";
			case BLOCK_PLACE -> "placed";
			case BLOCK_INTERACT -> "clicked";
			case CONTAINER_REMOVE -> "removed";
			case CONTAINER_ADD -> "added";
			case ENTITY_KILL -> "killed";
			case ENTITY_INTERACT -> "interacted with";
			case SIGN_EDIT -> "edited";
			case CHAT -> "said:";
			case COMMAND -> "ran:";
			case SESSION_JOIN -> "logged in";
			case SESSION_QUIT -> "logged out";
			case ITEM_DROP -> "dropped";
			case ITEM_PICKUP -> "picked up";
			case BLOCK_EXPLODE -> "exploded";
			case BLOCK_BURN -> "burned";
			case BLOCK_FLOW -> "washed";
			case BLOCK_DECAY -> "decayed";
			case BLOCK_FALL -> "fell";
			case BLOCK_PISTON -> "moved";
		};
	}

	public static String formatElapsed(long seconds) {
		if (seconds < 60) {
			return isRu() ? (seconds + "с назад") : (seconds + "s ago");
		}
		if (seconds < 3600) {
			long m = seconds / 60;
			return isRu() ? (m + "м назад") : (m + "m ago");
		}
		if (seconds < 86400) {
			double h = seconds / 3600.0;
			return String.format(java.util.Locale.ROOT, isRu() ? "%.1fч назад" : "%.1fh ago", h);
		}
		double d = seconds / 86400.0;
		return String.format(java.util.Locale.ROOT, isRu() ? "%.1fд назад" : "%.1fd ago", d);
	}

	public static String shortWorld(String world) {
		if (world == null) {
			return "world";
		}
		return switch (world) {
			case "minecraft:overworld" -> "overworld";
			case "minecraft:the_nether" -> "nether";
			case "minecraft:the_end" -> "end";
			default -> world.startsWith("minecraft:") ? world.substring("minecraft:".length()) : world;
		};
	}
}
