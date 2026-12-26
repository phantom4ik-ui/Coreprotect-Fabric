package net.coreprotect.fabric.hooks;

import net.coreprotect.fabric.CoreProtectFabric;
import net.coreprotect.fabric.db.SerializationUtil;
import net.coreprotect.fabric.model.ActionType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.BellBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.CakeBlock;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.CandleCakeBlock;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DragonEggBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.GrindstoneBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.LoomBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.SmithingTableBlock;
import net.minecraft.world.level.block.StonecutterBlock;
import net.minecraft.world.level.block.TntBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class EventRegistrar {
	private static final Map<BlockPos, PendingBreak> PENDING_BREAKS = new ConcurrentHashMap<>();

	private record PendingBreak(BlockState state, BlockEntity blockEntity, String serializedNbt) {
	}

	private EventRegistrar() {
	}

	public static void registerAll() {
		// Inspector left-click interception
		AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
			if (!world.isClientSide() && player instanceof ServerPlayer sp
					&& CoreProtectFabric.getInspector() != null
					&& CoreProtectFabric.getInspector().isInspecting(sp)) {
				if (hand == InteractionHand.MAIN_HAND) {
					CoreProtectFabric.getInspector().inspectBlock(sp, (ServerLevel) world, pos, false);
				}
				return InteractionResult.FAIL;
			}
			return InteractionResult.PASS;
		});

		// Pre-break snapshot (captures full BlockEntity NBT before Minecraft drops/clears it!)
		PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> {
			if (!world.isClientSide() && player instanceof ServerPlayer sp) {
				if (CoreProtectFabric.getInspector() != null && CoreProtectFabric.getInspector().isInspecting(sp)) {
					CoreProtectFabric.getInspector().inspectBlock(sp, (ServerLevel) world, pos, false);
					return false;
				}
				if (world instanceof ServerLevel sl) {
					String nbt = SerializationUtil.serializeBlockEntity(blockEntity, sl.registryAccess());
					PENDING_BREAKS.put(pos.immutable(), new PendingBreak(state, blockEntity, nbt));
				}
			}
			return true;
		});

		// Post-break log
		PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, blockEntity) -> {
			if (!world.isClientSide() && world instanceof ServerLevel sl) {
				PendingBreak pending = PENDING_BREAKS.remove(pos);
				BlockState oldState = pending != null ? pending.state() : state;
				if (pending != null && pending.serializedNbt() != null) {
					if (!LogRecorder.isSuppressingLogs() && (CoreProtectFabric.getConfig() == null || CoreProtectFabric.getConfig().logBlockBreak)) {
						CoreProtectFabric.getQueue().enqueue(net.coreprotect.fabric.model.LogEntry.create(
								player.getGameProfile().name(),
								player.getUUID().toString(),
								LogRecorder.worldKey(sl),
								pos,
								ActionType.BLOCK_BREAK,
								SerializationUtil.blockId(oldState),
								1,
								SerializationUtil.serializeBlockState(oldState),
								null,
								pending.serializedNbt(),
								null,
								null
						));
					}
				} else {
					LogRecorder.logBlockBreak(sl, pos, oldState, blockEntity,
							player.getGameProfile().name(), player.getUUID().toString(), ActionType.BLOCK_BREAK);
				}
			}
		});

		PlayerBlockBreakEvents.CANCELED.register((world, player, pos, state, blockEntity) -> PENDING_BREAKS.remove(pos));

		// Right-click block: inspector OR interaction logging
		UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
			if (world.isClientSide() || !(player instanceof ServerPlayer sp) || !(world instanceof ServerLevel sl)) {
				return InteractionResult.PASS;
			}
			if (hand != InteractionHand.MAIN_HAND) {
				if (CoreProtectFabric.getInspector() != null && CoreProtectFabric.getInspector().isInspecting(sp)) {
					return InteractionResult.FAIL;
				}
				return InteractionResult.PASS;
			}
			BlockPos clickedPos = hitResult.getBlockPos();
			if (CoreProtectFabric.getInspector() != null && CoreProtectFabric.getInspector().isInspecting(sp)) {
				BlockState clickedState = sl.getBlockState(clickedPos);
				boolean isContainerOrEntity = clickedState.hasBlockEntity();
				if (isContainerOrEntity || sp.isShiftKeyDown()) {
					CoreProtectFabric.getInspector().inspectBlock(sp, sl, clickedPos, isContainerOrEntity);
				} else {
					BlockPos adjacent = clickedPos.relative(hitResult.getDirection());
					CoreProtectFabric.getInspector().inspectBlock(sp, sl, adjacent, false);
				}
				return InteractionResult.FAIL;
			}

			BlockState state = sl.getBlockState(clickedPos);
			if (isLoggableInteractBlock(state)) {
				LogRecorder.logBlockInteract(sl, clickedPos, state, sp);
			}
			return InteractionResult.PASS;
		});

		// Entity right-click: inspector OR interaction
		UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
			if (world.isClientSide() || !(player instanceof ServerPlayer sp) || !(world instanceof ServerLevel sl)) {
				return InteractionResult.PASS;
			}
			if (hand == InteractionHand.MAIN_HAND
					&& CoreProtectFabric.getInspector() != null
					&& CoreProtectFabric.getInspector().isInspecting(sp)) {
				CoreProtectFabric.getInspector().inspectBlock(sp, sl, entity.blockPosition(), false);
				return InteractionResult.FAIL;
			}
			return InteractionResult.PASS;
		});

		// Entity death / kill logging (with full NBT for rollback respawn!)
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> {
			if (entity.level() instanceof ServerLevel sl) {
				Entity killer = damageSource.getEntity();
				if (killer == null) {
					killer = damageSource.getDirectEntity();
				}
				LogRecorder.logEntityKill(sl, entity, killer);
			}
		});

		// Chat logging
		ServerMessageEvents.CHAT_MESSAGE.register((message, sender, params) -> {
			if (sender != null && message != null) {
				LogRecorder.logChat(sender, message.signedContent());
			}
		});

		// Session join/quit logging
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			if (handler.player != null) {
				LogRecorder.logSession(handler.player, true);
			}
		});

		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			if (handler.player != null) {
				LogRecorder.logSession(handler.player, false);
				if (CoreProtectFabric.getInspector() != null) {
					CoreProtectFabric.getInspector().onPlayerDisconnect(handler.player);
				}
				if (CoreProtectFabric.getRollbackEngine() != null) {
					CoreProtectFabric.getRollbackEngine().onPlayerDisconnect(handler.player);
				}
			}
		});

		// Tick rollback & preview scheduler
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (CoreProtectFabric.getRollbackEngine() != null) {
				CoreProtectFabric.getRollbackEngine().tick(server);
			}
		});
	}

	private static boolean isLoggableInteractBlock(BlockState state) {
		Block b = state.getBlock();
		return state.hasBlockEntity()
				|| b instanceof BaseEntityBlock
				|| b instanceof DoorBlock
				|| b instanceof TrapDoorBlock
				|| b instanceof FenceGateBlock
				|| b instanceof ButtonBlock
				|| b instanceof LeverBlock
				|| b instanceof RepeaterBlock
				|| b instanceof ComparatorBlock
				|| b instanceof NoteBlock
				|| b instanceof BellBlock
				|| b instanceof BedBlock
				|| b instanceof RespawnAnchorBlock
				|| b instanceof AnvilBlock
				|| b instanceof CraftingTableBlock
				|| b instanceof GrindstoneBlock
				|| b instanceof LoomBlock
				|| b instanceof SmithingTableBlock
				|| b instanceof StonecutterBlock
				|| b instanceof CakeBlock
				|| b instanceof CandleBlock
				|| b instanceof CandleCakeBlock
				|| b instanceof DragonEggBlock
				|| b instanceof TntBlock;
	}
}
