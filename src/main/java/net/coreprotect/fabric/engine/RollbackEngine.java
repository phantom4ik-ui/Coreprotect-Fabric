package net.coreprotect.fabric.engine;

import net.coreprotect.fabric.CoreProtectFabric;
import net.coreprotect.fabric.db.DatabaseManager;
import net.coreprotect.fabric.db.SerializationUtil;
import net.coreprotect.fabric.hooks.LogRecorder;
import net.coreprotect.fabric.lang.Messages;
import net.coreprotect.fabric.model.ActionType;
import net.coreprotect.fabric.model.LogEntry;
import net.coreprotect.fabric.model.QueryFilter;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class RollbackEngine {
	private final Queue<ActiveTask> activeTasks = new ConcurrentLinkedQueue<>();
	private final Map<UUID, PreviewSession> previews = new ConcurrentHashMap<>();
	private final ExecutorService dbExecutor = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "CoreProtect-Fabric-Rollback");
		t.setDaemon(true);
		return t;
	});

	private static final class ActiveTask {
		final CommandSourceStack source;
		final String actorName;
		final List<LogEntry> entries;
		final boolean restore;
		final boolean recordUndo;
		final boolean silent;
		final long startMs;
		int cursor = 0;
		int blocksChanged = 0;
		int containersChanged = 0;
		int entitiesChanged = 0;
		final List<Long> appliedIds = new ArrayList<>();

		ActiveTask(CommandSourceStack source, String actorName, List<LogEntry> entries, boolean restore, boolean recordUndo, boolean silent) {
			this.source = source;
			this.actorName = actorName;
			this.entries = entries;
			this.restore = restore;
			this.recordUndo = recordUndo;
			this.silent = silent;
			this.startMs = System.currentTimeMillis();
		}
	}

	private record PreviewSession(
			UUID playerUuid,
			String worldKey,
			boolean restore,
			List<LogEntry> entries,
			Map<BlockPos, BlockState> previewStates,
			long expiresAtMs
	) {
	}

	public void startRollbackOrRestore(CommandSourceStack source, QueryFilter filter, boolean restore) {
		DatabaseManager db = CoreProtectFabric.getDatabase();
		if (db == null) {
			source.sendFailure(Messages.error("База данных не инициализирована.", "Database is not initialized."));
			return;
		}
		filter.setRolledBackOnly(restore);
		int maxEntries = CoreProtectFabric.getConfig().maxRollbackEntries;
		MinecraftServer server = source.getServer();

		if (!filter.isSilent()) {
			source.sendSuccess(() -> Messages.info(
					restore ? "Подготовка восстановления..." : "Подготовка отката...",
					restore ? "Preparing restore..." : "Preparing rollback..."
			), false);
		}

		dbExecutor.submit(() -> {
			try {
				if (CoreProtectFabric.getQueue() != null) {
					CoreProtectFabric.getQueue().flushNowSync();
				}
				List<LogEntry> raw = db.queryLogs(filter, restore, maxEntries, 0);
				List<LogEntry> actionable = raw.stream()
						.filter(e -> e.action().isRollbackable())
						.toList();

				if (actionable.isEmpty()) {
					server.execute(() -> source.sendSuccess(() -> Messages.info(
							"Нет подходящих изменений для " + (restore ? "восстановления." : "отката."),
							"No matching changes found to " + (restore ? "restore." : "rollback.")
					), false));
					return;
				}

				if (filter.isPreview()) {
					ServerPlayer player = source.getPlayer();
					if (player == null) {
						server.execute(() -> source.sendFailure(Messages.error(
								"Предпросмотр (#preview) доступен только игрокам.",
								"#preview is only available to players."
						)));
						return;
					}
					server.execute(() -> startPreview(player, actionable, restore));
					return;
				}

				ActiveTask task = new ActiveTask(source, source.getTextName(), actionable, restore, true, filter.isSilent());
				activeTasks.offer(task);
			} catch (Exception e) {
				CoreProtectFabric.LOGGER.error("Failed to prepare rollback/restore", e);
				server.execute(() -> source.sendFailure(Messages.error(
						"Ошибка подготовки операции: " + e.getMessage(),
						"Error preparing operation: " + e.getMessage()
				)));
			}
		});
	}

	private void startPreview(ServerPlayer player, List<LogEntry> entries, boolean restore) {
		cancelPreview(player, false);
		ServerLevel level = player.level();
		String playerWorld = LogRecorder.worldKey(level);

		Map<BlockPos, BlockState> finalStates = new LinkedHashMap<>();
		for (LogEntry entry : entries) {
			if (!playerWorld.equals(entry.world()) || !entry.action().isBlockChange()) {
				continue;
			}
			BlockState targetState = resolveTargetBlockState(entry, restore);
			if (targetState != null) {
				finalStates.put(entry.blockPos(), targetState);
			}
		}

		for (Map.Entry<BlockPos, BlockState> e : finalStates.entrySet()) {
			player.connection.send(new ClientboundBlockUpdatePacket(e.getKey(), e.getValue()));
		}

		long ttlMs = CoreProtectFabric.getConfig().previewTimeoutSeconds * 1000L;
		previews.put(player.getUUID(), new PreviewSession(
				player.getUUID(),
				playerWorld,
				restore,
				entries,
				finalStates,
				System.currentTimeMillis() + ttlMs
		));

		player.sendSystemMessage(Messages.success(
				"Предпросмотр активен (" + finalStates.size() + " блоков, " + entries.size() + " записей). Выполните /co apply чтобы применить или /co cancel для отмены.",
				"Preview active (" + finalStates.size() + " blocks, " + entries.size() + " entries). Run /co apply to commit or /co cancel to discard."
		));
	}

	public void applyPreview(ServerPlayer player) {
		PreviewSession session = previews.remove(player.getUUID());
		if (session == null) {
			player.sendSystemMessage(Messages.error(
					"У вас нет активного предпросмотра.",
					"You do not have an active preview."
			));
			return;
		}
		ActiveTask task = new ActiveTask(
				player.createCommandSourceStack(),
				player.getGameProfile().name(),
				session.entries(),
				session.restore(),
				true,
				false
		);
		activeTasks.offer(task);
	}

	public void cancelPreviewOrTasks(CommandSourceStack source) {
		ServerPlayer player = source.getPlayer();
		if (player != null && previews.containsKey(player.getUUID())) {
			cancelPreview(player, true);
			return;
		}
		int removed = 0;
		String name = source.getTextName();
		for (ActiveTask t : activeTasks) {
			if (t.actorName.equalsIgnoreCase(name)) {
				activeTasks.remove(t);
				removed++;
			}
		}
		if (removed > 0) {
			source.sendSuccess(() -> Messages.info("Активная операция отменена.", "Active rollback/restore cancelled."), false);
		} else {
			source.sendFailure(Messages.error("Нет активного предпросмотра или операции.", "No active preview or task to cancel."));
		}
	}

	public void cancelPreview(ServerPlayer player, boolean notify) {
		PreviewSession session = previews.remove(player.getUUID());
		if (session == null) {
			return;
		}
		ServerLevel level = resolveLevel(player.level().getServer(), session.worldKey());
		if (level != null && player.level() == level) {
			for (BlockPos pos : session.previewStates().keySet()) {
				player.connection.send(new ClientboundBlockUpdatePacket(pos, level.getBlockState(pos)));
			}
		}
		if (notify) {
			player.sendSystemMessage(Messages.info("Предпросмотр отменён.", "Preview cancelled."));
		}
	}

	public void undoLast(CommandSourceStack source) {
		DatabaseManager db = CoreProtectFabric.getDatabase();
		if (db == null) {
			source.sendFailure(Messages.error("База данных не инициализирована.", "Database is not initialized."));
			return;
		}
		String actor = source.getTextName();
		MinecraftServer server = source.getServer();

		dbExecutor.submit(() -> {
			try {
				DatabaseManager.RollbackRecord rec = db.popLastRollback(actor);
				if (rec == null || rec.logIds().isEmpty()) {
					server.execute(() -> source.sendFailure(Messages.error(
							"Нет операций для отмены (/co undo).",
							"No previous rollback/restore found to undo."
					)));
					return;
				}
				boolean nowRestore = !rec.isRestore();
				List<LogEntry> entries = db.queryByIds(rec.logIds(), nowRestore);
				if (entries.isEmpty()) {
					server.execute(() -> source.sendFailure(Messages.error(
							"Записи последней операции больше не существуют в базе.",
							"Entries for your last rollback no longer exist."
					)));
					return;
				}
				activeTasks.offer(new ActiveTask(source, actor, entries, nowRestore, false, false));
			} catch (Exception e) {
				CoreProtectFabric.LOGGER.error("Undo failed", e);
				server.execute(() -> source.sendFailure(Messages.error(
						"Ошибка отмены: " + e.getMessage(),
						"Undo error: " + e.getMessage()
				)));
			}
		});
	}

	public void onPlayerDisconnect(ServerPlayer player) {
		if (player != null) {
			previews.remove(player.getUUID());
		}
	}

	public int getActiveTaskCount() {
		return activeTasks.size();
	}

	public void tick(MinecraftServer server) {
		// Expire timed-out previews
		long now = System.currentTimeMillis();
		for (Map.Entry<UUID, PreviewSession> e : previews.entrySet()) {
			if (now > e.getValue().expiresAtMs()) {
				ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
				if (p != null) {
					cancelPreview(p, true);
				} else {
					previews.remove(e.getKey());
				}
			}
		}

		ActiveTask task = activeTasks.peek();
		if (task == null) {
			return;
		}

		int budget = CoreProtectFabric.getConfig().rollbackOperationsPerTick;
		int processed = 0;

		LogRecorder.setRollbackActive(true);
		try {
			while (processed < budget && task.cursor < task.entries.size()) {
				LogEntry entry = task.entries.get(task.cursor++);
				if (applySingleEntry(server, entry, task.restore, task)) {
					task.appliedIds.add(entry.id());
				}
				processed++;
			}
		} finally {
			LogRecorder.setRollbackActive(false);
		}

		if (task.cursor >= task.entries.size()) {
			activeTasks.poll();
			finishTask(task);
		}
	}

	private boolean applySingleEntry(MinecraftServer server, LogEntry entry, boolean restore, ActiveTask stats) {
		ServerLevel level = resolveLevel(server, entry.world());
		if (level == null) {
			return false;
		}
		ActionType action = entry.action();
		BlockPos pos = entry.blockPos();

		if (action.isBlockChange()) {
			BlockState targetState = resolveTargetBlockState(entry, restore);
			if (targetState == null) {
				return false;
			}
			level.setBlock(pos, targetState, Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
			String nbtToApply = restore ? entry.newNbt() : entry.oldNbt();
			if (nbtToApply != null && !nbtToApply.isBlank()) {
				SerializationUtil.applyBlockEntityNbt(level, pos, nbtToApply);
			}
			stats.blocksChanged++;
			return true;
		}

		if (action.isContainerChange()) {
			BlockEntity be = level.getBlockEntity(pos);
			if (!(be instanceof Container container)) {
				return false;
			}
			boolean shouldInsert = restore ? (action == ActionType.CONTAINER_ADD) : (action == ActionType.CONTAINER_REMOVE);
			String nbt = action == ActionType.CONTAINER_ADD ? entry.newNbt() : entry.oldNbt();
			ItemStack template = SerializationUtil.deserializeItemStack(nbt, entry.target(), entry.amount(), level.registryAccess());
			if (template.isEmpty()) {
				return false;
			}
			boolean ok = shouldInsert
					? insertIntoContainer(container, template)
					: removeFromContainer(container, template);
			if (ok) {
				container.setChanged();
				stats.containersChanged++;
			}
			return ok;
		}

		if (action == ActionType.ENTITY_KILL && !restore) {
			if (!"minecraft:player".equals(entry.target())) {
				if (SerializationUtil.respawnEntity(level, pos, entry.oldNbt(), entry.target())) {
					stats.entitiesChanged++;
					return true;
				}
			}
		}

		return false;
	}

	private static BlockState resolveTargetBlockState(LogEntry entry, boolean restore) {
		ActionType action = entry.action();
		if (action == ActionType.SIGN_EDIT) {
			if (entry.newState() != null) {
				return SerializationUtil.deserializeBlockState(entry.newState(), entry.target());
			}
			return null;
		}
		if (restore) {
			// Re-apply original action
			if (action == ActionType.BLOCK_PLACE || (action == ActionType.BLOCK_PISTON && entry.newState() != null)) {
				return SerializationUtil.deserializeBlockState(entry.newState(), entry.target());
			}
			return Blocks.AIR.defaultBlockState();
		} else {
			// Rollback original action
			if (action == ActionType.BLOCK_PLACE || (action == ActionType.BLOCK_PISTON && entry.newState() != null)) {
				if (entry.oldState() != null && !entry.oldState().isBlank()) {
					return SerializationUtil.deserializeBlockState(entry.oldState(), null);
				}
				return Blocks.AIR.defaultBlockState();
			}
			return SerializationUtil.deserializeBlockState(entry.oldState(), entry.target());
		}
	}

	private static boolean insertIntoContainer(Container container, ItemStack stack) {
		int remaining = stack.getCount();
		int maxStack = stack.getMaxStackSize();
		for (int i = 0; i < container.getContainerSize() && remaining > 0; i++) {
			ItemStack slot = container.getItem(i);
			if (!slot.isEmpty() && ItemStack.isSameItemSameComponents(slot, stack) && slot.getCount() < maxStack) {
				int canAdd = Math.min(remaining, maxStack - slot.getCount());
				slot.grow(canAdd);
				remaining -= canAdd;
			}
		}
		for (int i = 0; i < container.getContainerSize() && remaining > 0; i++) {
			if (container.getItem(i).isEmpty()) {
				int toPut = Math.min(remaining, maxStack);
				container.setItem(i, stack.copyWithCount(toPut));
				remaining -= toPut;
			}
		}
		return remaining < stack.getCount();
	}

	private static boolean removeFromContainer(Container container, ItemStack template) {
		int toRemove = template.getCount();
		int removed = 0;
		for (int i = 0; i < container.getContainerSize() && toRemove > 0; i++) {
			ItemStack slot = container.getItem(i);
			if (!slot.isEmpty() && ItemStack.isSameItemSameComponents(slot, template)) {
				int take = Math.min(toRemove, slot.getCount());
				slot.shrink(take);
				if (slot.isEmpty()) {
					container.setItem(i, ItemStack.EMPTY);
				}
				toRemove -= take;
				removed += take;
			}
		}
		return removed > 0;
	}

	private void finishTask(ActiveTask task) {
		long elapsedMs = Math.max(1L, System.currentTimeMillis() - task.startMs);
		double seconds = elapsedMs / 1000.0;
		DatabaseManager db = CoreProtectFabric.getDatabase();

		dbExecutor.submit(() -> {
			try {
				if (db != null && !task.appliedIds.isEmpty()) {
					db.setRolledBack(task.appliedIds, !task.restore);
					if (task.recordUndo) {
						db.recordRollback(task.actorName, task.restore, task.appliedIds);
					}
				}
			} catch (Exception e) {
				CoreProtectFabric.LOGGER.error("Failed to update rolled_back flags in DB", e);
			}
		});

		if (!task.silent) {
			String ruSummary = String.format(java.util.Locale.ROOT,
					"%s завершён за %.2fс. Блоков: %d | Контейнеров: %d | Сущностей: %d",
					task.restore ? "Восстановление" : "Откат",
					seconds, task.blocksChanged, task.containersChanged, task.entitiesChanged);
			String enSummary = String.format(java.util.Locale.ROOT,
					"%s completed in %.2fs. Blocks: %d | Containers: %d | Entities: %d",
					task.restore ? "Restore" : "Rollback",
					seconds, task.blocksChanged, task.containersChanged, task.entitiesChanged);
			task.source.sendSuccess(() -> Messages.success(ruSummary, enSummary), true);
		}
	}

	public static ServerLevel resolveLevel(MinecraftServer server, String worldKey) {
		if (server == null || worldKey == null) {
			return null;
		}
		Identifier id = Identifier.tryParse(worldKey);
		if (id == null) {
			return null;
		}
		ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, id);
		return server.getLevel(key);
	}

	public void shutdown() {
		activeTasks.clear();
		previews.clear();
		dbExecutor.shutdownNow();
	}
}
