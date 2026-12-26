package net.coreprotect.fabric.engine;

import net.coreprotect.fabric.CoreProtectFabric;
import net.coreprotect.fabric.db.DatabaseManager;
import net.coreprotect.fabric.hooks.LogRecorder;
import net.coreprotect.fabric.lang.Messages;
import net.coreprotect.fabric.model.ActionType;
import net.coreprotect.fabric.model.LogEntry;
import net.coreprotect.fabric.model.QueryFilter;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class InspectorManager {
	private static final UUID CONSOLE_UUID = new UUID(0L, 0L);

	private final Set<UUID> inspectingPlayers = ConcurrentHashMap.newKeySet();
	private final Map<UUID, QueryFilter> lastQueries = new ConcurrentHashMap<>();
	private final Map<UUID, Long> clickCooldowns = new ConcurrentHashMap<>();
	private final ExecutorService queryExecutor = Executors.newFixedThreadPool(2, r -> {
		Thread t = new Thread(r, "CoreProtect-Fabric-Lookup");
		t.setDaemon(true);
		return t;
	});

	public boolean toggleInspector(ServerPlayer player) {
		UUID id = player.getUUID();
		if (inspectingPlayers.remove(id)) {
			player.sendSystemMessage(Messages.info("Инспектор выключен.", "Inspector now disabled."));
			return false;
		} else {
			inspectingPlayers.add(id);
			player.sendSystemMessage(Messages.success(
					"Инспектор включён. ЛКМ — история блока, ПКМ — соседний блок / содержимое контейнера.",
					"Inspector now enabled. Left-click for block history, right-click for adjacent block / container."
			));
			return true;
		}
	}

	public boolean isInspecting(ServerPlayer player) {
		return player != null && inspectingPlayers.contains(player.getUUID());
	}

	public void onPlayerDisconnect(ServerPlayer player) {
		if (player != null) {
			inspectingPlayers.remove(player.getUUID());
			clickCooldowns.remove(player.getUUID());
		}
	}

	public void inspectBlock(ServerPlayer player, ServerLevel level, BlockPos pos, boolean preferContainer) {
		long now = System.currentTimeMillis();
		Long prev = clickCooldowns.get(player.getUUID());
		if (prev != null && now - prev < 180L) {
			return;
		}
		clickCooldowns.put(player.getUUID(), now);

		QueryFilter filter = new QueryFilter();
		filter.setWorld(LogRecorder.worldKey(level));
		filter.setExactPos(pos.immutable());
		filter.setPage(1);
		filter.setPageSize(CoreProtectFabric.getConfig().defaultLinesPerPage);
		if (preferContainer) {
			// Show container + block + click + sign actions on container blocks
			filter.getIncludeActions().add(ActionType.CONTAINER_ADD);
			filter.getIncludeActions().add(ActionType.CONTAINER_REMOVE);
			filter.getIncludeActions().add(ActionType.BLOCK_PLACE);
			filter.getIncludeActions().add(ActionType.BLOCK_BREAK);
			filter.getIncludeActions().add(ActionType.BLOCK_INTERACT);
			filter.getIncludeActions().add(ActionType.SIGN_EDIT);
		}
		runLookup(player.createCommandSourceStack(), filter, false);
	}

	public void runLookupPage(CommandSourceStack source, int page, Integer customPageSize) {
		UUID key = sourceKey(source);
		QueryFilter last = lastQueries.get(key);
		if (last == null) {
			source.sendFailure(Messages.error(
					"Нет предыдущего поиска для переключения страниц.",
					"No previous lookup found to paginate."
			));
			return;
		}
		int size = customPageSize != null ? customPageSize : last.getPageSize();
		runLookup(source, last.copyWithPage(page, size), last.getExactPos() == null);
	}

	public void runLookup(CommandSourceStack source, QueryFilter filter, boolean showCoords) {
		DatabaseManager db = CoreProtectFabric.getDatabase();
		if (db == null) {
			source.sendFailure(Messages.error("База данных не инициализирована.", "Database is not initialized."));
			return;
		}
		UUID key = sourceKey(source);
		lastQueries.put(key, filter);
		MinecraftServer server = source.getServer();

		queryExecutor.submit(() -> {
			try {
				if (CoreProtectFabric.getQueue() != null) {
					CoreProtectFabric.getQueue().flushNowSync();
				}
				int total = db.countLogs(filter);
				if (filter.isCountOnly()) {
					server.execute(() -> source.sendSuccess(() -> Messages.info(
							"Найдено записей: " + total,
							"Matching rows found: " + total
					), false));
					return;
				}
				if (total == 0) {
					server.execute(() -> {
						if (filter.getExactPos() != null) {
							BlockPos p = filter.getExactPos();
							source.sendSuccess(() -> Messages.info(
									"Нет записей для блока (" + p.getX() + ", " + p.getY() + ", " + p.getZ() + ").",
									"No data found for block (" + p.getX() + ", " + p.getY() + ", " + p.getZ() + ")."
							), false);
						} else {
							source.sendSuccess(() -> Messages.info(
									"По заданному фильтру записей не найдено.",
									"No results found for that lookup."
							), false);
						}
					});
					return;
				}

				int pageSize = filter.getPageSize();
				int totalPages = Math.max(1, (int) Math.ceil((double) total / pageSize));
				int page = Math.min(filter.getPage(), totalPages);
				int offset = (page - 1) * pageSize;
				List<LogEntry> rows = db.queryLogs(filter, false, pageSize, offset);

				server.execute(() -> {
					if (filter.getExactPos() != null) {
						BlockPos p = filter.getExactPos();
						source.sendSuccess(() -> Messages.header(
								"(x" + p.getX() + "/y" + p.getY() + "/z" + p.getZ() + ")",
								"(x" + p.getX() + "/y" + p.getY() + "/z" + p.getZ() + ")"
						), false);
					} else {
						source.sendSuccess(() -> Messages.header("Результаты поиска", "Lookup Results"), false);
					}
					for (LogEntry row : rows) {
						source.sendSuccess(() -> Messages.formatEntry(row, showCoords), false);
					}
					if (totalPages > 1 || total > pageSize) {
						source.sendSuccess(() -> Messages.paginationBar(page, totalPages, total), false);
					} else {
						source.sendSuccess(() -> Component.literal("-----").withStyle(ChatFormatting.WHITE), false);
					}
				});
			} catch (Exception e) {
				CoreProtectFabric.LOGGER.error("Lookup query failed", e);
				server.execute(() -> source.sendFailure(Messages.error(
						"Ошибка поиска: " + e.getMessage(),
						"Lookup error: " + e.getMessage()
				)));
			}
		});
	}

	private static UUID sourceKey(CommandSourceStack source) {
		ServerPlayer player = source.getPlayer();
		return player != null ? player.getUUID() : CONSOLE_UUID;
	}

	public void shutdown() {
		queryExecutor.shutdownNow();
	}
}
