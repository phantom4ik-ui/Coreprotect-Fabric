package net.coreprotect.fabric.hooks;

import net.coreprotect.fabric.CoreProtectFabric;
import net.coreprotect.fabric.config.CoreProtectConfig;
import net.coreprotect.fabric.db.AsyncLoggerQueue;
import net.coreprotect.fabric.db.SerializationUtil;
import net.coreprotect.fabric.mixin.CompoundContainerAccessor;
import net.coreprotect.fabric.model.ActionType;
import net.coreprotect.fabric.model.LogEntry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.concurrent.atomic.AtomicBoolean;

public final class LogRecorder {
	private static final AtomicBoolean ROLLBACK_ACTIVE = new AtomicBoolean(false);

	private LogRecorder() {
	}

	public static void setRollbackActive(boolean active) {
		ROLLBACK_ACTIVE.set(active);
	}

	public static boolean isSuppressingLogs() {
		return ROLLBACK_ACTIVE.get() || CoreProtectFabric.getQueue() == null;
	}

	public static String worldKey(Level level) {
		if (level == null) {
			return "minecraft:overworld";
		}
		return level.dimension().identifier().toString();
	}

	public static String actorName(Entity entity, String fallback) {
		if (entity instanceof Player p) {
			return p.getGameProfile().name();
		}
		if (entity != null) {
			String id = SerializationUtil.entityId(entity);
			String shortId = id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
			return "#" + shortId;
		}
		return fallback;
	}

	public static String actorUuid(Entity entity) {
		if (entity instanceof Player p) {
			return p.getUUID().toString();
		}
		return null;
	}

	public static BlockPos resolveContainerPos(Container container) {
		if (container instanceof BlockEntity be) {
			return be.getBlockPos();
		}
		if (container instanceof CompoundContainer cc) {
			CompoundContainerAccessor acc = (CompoundContainerAccessor) cc;
			BlockPos pos1 = resolveContainerPos(acc.coreprotect$getContainer1());
			if (pos1 != null) {
				return pos1;
			}
			return resolveContainerPos(acc.coreprotect$getContainer2());
		}
		return null;
	}

	public static ServerLevel resolveContainerLevel(Container container) {
		if (container instanceof BlockEntity be && be.getLevel() instanceof ServerLevel sl) {
			return sl;
		}
		if (container instanceof CompoundContainer cc) {
			CompoundContainerAccessor acc = (CompoundContainerAccessor) cc;
			ServerLevel l1 = resolveContainerLevel(acc.coreprotect$getContainer1());
			if (l1 != null) {
				return l1;
			}
			return resolveContainerLevel(acc.coreprotect$getContainer2());
		}
		return null;
	}

	private static void submit(LogEntry entry) {
		if (isSuppressingLogs()) {
			return;
		}
		AsyncLoggerQueue q = CoreProtectFabric.getQueue();
		if (q != null) {
			q.enqueue(entry);
		}
	}

	public static void logBlockBreak(ServerLevel level, BlockPos pos, BlockState oldState, BlockEntity oldBe,
									 String actor, String actorUuid, ActionType type) {
		if (isSuppressingLogs() || oldState == null || oldState.isAir()) {
			return;
		}
		CoreProtectConfig cfg = CoreProtectFabric.getConfig();
		if (cfg != null) {
			if (type == ActionType.BLOCK_BREAK && !cfg.logBlockBreak) return;
			if (type == ActionType.BLOCK_EXPLODE && !cfg.logBlockExplode) return;
			if (type == ActionType.BLOCK_BURN && !cfg.logBlockBurn) return;
			if (type == ActionType.BLOCK_FLOW && !cfg.logBlockFlow) return;
			if (type == ActionType.BLOCK_DECAY && !cfg.logBlockDecay) return;
			if (type == ActionType.BLOCK_FALL && !cfg.logBlockGravity) return;
			if (type == ActionType.BLOCK_PISTON && !cfg.logBlockPiston) return;
		}
		String oldStateStr = SerializationUtil.serializeBlockState(oldState);
		String oldNbt = SerializationUtil.serializeBlockEntity(oldBe, level.registryAccess());
		submit(LogEntry.create(
				actor,
				actorUuid,
				worldKey(level),
				pos,
				type,
				SerializationUtil.blockId(oldState),
				1,
				oldStateStr,
				null,
				oldNbt,
				null,
				null
		));
	}

	public static void logBlockPlace(ServerLevel level, BlockPos pos, BlockState oldState, BlockEntity oldBe,
									 BlockState newState, String actor, String actorUuid, ActionType type) {
		if (isSuppressingLogs() || newState == null) {
			return;
		}
		CoreProtectConfig cfg = CoreProtectFabric.getConfig();
		if (cfg != null) {
			if (type == ActionType.BLOCK_PLACE && !cfg.logBlockPlace) return;
			if (type == ActionType.BLOCK_PISTON && !cfg.logBlockPiston) return;
		}
		String oldStateStr = (oldState != null && !oldState.isAir()) ? SerializationUtil.serializeBlockState(oldState) : null;
		String oldNbt = SerializationUtil.serializeBlockEntity(oldBe, level.registryAccess());
		String newStateStr = SerializationUtil.serializeBlockState(newState);
		submit(LogEntry.create(
				actor,
				actorUuid,
				worldKey(level),
				pos,
				type,
				SerializationUtil.blockId(newState),
				1,
				oldStateStr,
				newStateStr,
				oldNbt,
				null,
				null
		));
	}

	public static void logBlockInteract(ServerLevel level, BlockPos pos, BlockState state, ServerPlayer player) {
		if (isSuppressingLogs() || state == null) {
			return;
		}
		CoreProtectConfig cfg = CoreProtectFabric.getConfig();
		if (cfg != null && !cfg.logBlockInteract) {
			return;
		}
		submit(LogEntry.create(
				player.getGameProfile().name(),
				player.getUUID().toString(),
				worldKey(level),
				pos,
				ActionType.BLOCK_INTERACT,
				SerializationUtil.blockId(state),
				1,
				null,
				null,
				null,
				null,
				null
		));
	}

	public static void logContainerTransaction(ServerLevel level, BlockPos pos, String actor, String actorUuid,
											   ItemStack stack, int amount, boolean added, String containerName) {
		if (isSuppressingLogs() || stack == null || stack.isEmpty() || amount <= 0 || pos == null) {
			return;
		}
		CoreProtectConfig cfg = CoreProtectFabric.getConfig();
		if (cfg != null) {
			if ("#hopper".equals(actor) && !cfg.logHoppers) return;
			if (!"#hopper".equals(actor) && !cfg.logContainers) return;
		}
		ItemStack copy = stack.copyWithCount(amount);
		String itemNbt = SerializationUtil.serializeItemStack(copy, level.registryAccess());
		submit(LogEntry.create(
				actor,
				actorUuid,
				worldKey(level),
				pos,
				added ? ActionType.CONTAINER_ADD : ActionType.CONTAINER_REMOVE,
				SerializationUtil.itemId(copy),
				amount,
				null,
				null,
				added ? null : itemNbt,
				added ? itemNbt : null,
				containerName
		));
	}

	public static void logEntityKill(ServerLevel level, Entity victim, Entity killer) {
		if (isSuppressingLogs() || victim == null) {
			return;
		}
		CoreProtectConfig cfg = CoreProtectFabric.getConfig();
		if (cfg != null && !cfg.logEntityKill) {
			return;
		}
		String actor = actorName(killer, "#environment");
		String uuid = actorUuid(killer);
		String entityNbt = (victim instanceof Player) ? null : SerializationUtil.serializeEntity(victim, level.registryAccess());
		String extra = victim.hasCustomName() && victim.getCustomName() != null
				? "Name: " + victim.getCustomName().getString()
				: null;
		submit(LogEntry.create(
				actor,
				uuid,
				worldKey(level),
				victim.blockPosition(),
				ActionType.ENTITY_KILL,
				SerializationUtil.entityId(victim),
				1,
				null,
				null,
				entityNbt,
				null,
				extra
		));
	}

	public static void logEntityInteract(ServerLevel level, Entity target, ServerPlayer player, String detail) {
		if (isSuppressingLogs() || target == null || player == null) {
			return;
		}
		CoreProtectConfig cfg = CoreProtectFabric.getConfig();
		if (cfg != null && !cfg.logEntityInteract) {
			return;
		}
		submit(LogEntry.create(
				player.getGameProfile().name(),
				player.getUUID().toString(),
				worldKey(level),
				target.blockPosition(),
				ActionType.ENTITY_INTERACT,
				SerializationUtil.entityId(target),
				1,
				null,
				null,
				null,
				null,
				detail
		));
	}

	public static void logSignEdit(ServerLevel level, BlockPos pos, BlockState state, BlockEntity signBe,
								   Player player, String textSummary) {
		if (isSuppressingLogs()) {
			return;
		}
		CoreProtectConfig cfg = CoreProtectFabric.getConfig();
		if (cfg != null && !cfg.logSignEdit) {
			return;
		}
		String newNbt = SerializationUtil.serializeBlockEntity(signBe, level.registryAccess());
		submit(LogEntry.create(
				actorName(player, "#sign"),
				actorUuid(player),
				worldKey(level),
				pos,
				ActionType.SIGN_EDIT,
				SerializationUtil.blockId(state),
				1,
				null,
				SerializationUtil.serializeBlockState(state),
				null,
				newNbt,
				textSummary
		));
	}

	public static void logChat(ServerPlayer player, String message) {
		if (isSuppressingLogs() || player == null || message == null) {
			return;
		}
		CoreProtectConfig cfg = CoreProtectFabric.getConfig();
		if (cfg != null && !cfg.logPlayerChat) {
			return;
		}
		submit(LogEntry.create(
				player.getGameProfile().name(),
				player.getUUID().toString(),
				worldKey(player.level()),
				player.blockPosition(),
				ActionType.CHAT,
				"chat",
				1,
				null,
				null,
				null,
				null,
				message
		));
	}

	public static void logCommand(ServerPlayer player, String rawCommand) {
		if (isSuppressingLogs() || player == null || rawCommand == null) {
			return;
		}
		CoreProtectConfig cfg = CoreProtectFabric.getConfig();
		if (cfg != null && (!cfg.logPlayerCommands || cfg.isCommandIgnored(rawCommand))) {
			return;
		}
		String normalized = rawCommand.startsWith("/") ? rawCommand : "/" + rawCommand;
		submit(LogEntry.create(
				player.getGameProfile().name(),
				player.getUUID().toString(),
				worldKey(player.level()),
				player.blockPosition(),
				ActionType.COMMAND,
				"command",
				1,
				null,
				null,
				null,
				null,
				normalized
		));
	}

	public static void logSession(ServerPlayer player, boolean joined) {
		if (isSuppressingLogs() || player == null) {
			return;
		}
		CoreProtectConfig cfg = CoreProtectFabric.getConfig();
		if (cfg != null && !cfg.logPlayerSessions) {
			return;
		}
		submit(LogEntry.create(
				player.getGameProfile().name(),
				player.getUUID().toString(),
				worldKey(player.level()),
				player.blockPosition(),
				joined ? ActionType.SESSION_JOIN : ActionType.SESSION_QUIT,
				joined ? "login" : "logout",
				1,
				null,
				null,
				null,
				null,
				null
		));
	}

	public static void logItemTransfer(ServerPlayer player, BlockPos pos, ItemStack stack, boolean pickup) {
		if (isSuppressingLogs() || player == null || stack == null || stack.isEmpty()) {
			return;
		}
		CoreProtectConfig cfg = CoreProtectFabric.getConfig();
		if (cfg != null) {
			if (pickup && !cfg.logItemPickups) return;
			if (!pickup && !cfg.logItemDrops) return;
		}
		String nbt = SerializationUtil.serializeItemStack(stack, player.level().registryAccess());
		submit(LogEntry.create(
				player.getGameProfile().name(),
				player.getUUID().toString(),
				worldKey(player.level()),
				pos,
				pickup ? ActionType.ITEM_PICKUP : ActionType.ITEM_DROP,
				SerializationUtil.itemId(stack),
				stack.getCount(),
				null,
				null,
				pickup ? null : nbt,
				pickup ? nbt : null,
				null
		));
	}
}
