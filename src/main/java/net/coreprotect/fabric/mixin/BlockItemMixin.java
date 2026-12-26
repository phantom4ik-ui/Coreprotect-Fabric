package net.coreprotect.fabric.mixin;

import net.coreprotect.fabric.hooks.LogRecorder;
import net.coreprotect.fabric.model.ActionType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockItem.class)
public class BlockItemMixin {
	@Unique
	private static final ThreadLocal<BlockState> coreprotect$oldState = new ThreadLocal<>();
	@Unique
	private static final ThreadLocal<BlockEntity> coreprotect$oldBe = new ThreadLocal<>();

	@Inject(method = "place", at = @At("HEAD"))
	private void coreprotect$captureBeforePlace(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
		if (context != null && context.getLevel() instanceof ServerLevel sl) {
			BlockPos pos = context.getClickedPos();
			coreprotect$oldState.set(sl.getBlockState(pos));
			coreprotect$oldBe.set(sl.getBlockEntity(pos));
		}
	}

	@Inject(method = "place", at = @At("RETURN"))
	private void coreprotect$logAfterPlace(BlockPlaceContext context, CallbackInfoReturnable<InteractionResult> cir) {
		BlockState oldState = coreprotect$oldState.get();
		BlockEntity oldBe = coreprotect$oldBe.get();
		coreprotect$oldState.remove();
		coreprotect$oldBe.remove();

		if (context == null || !(context.getLevel() instanceof ServerLevel sl)) {
			return;
		}
		InteractionResult res = cir.getReturnValue();
		if (res == null || !res.consumesAction()) {
			return;
		}
		BlockPos pos = context.getClickedPos();
		BlockState newState = sl.getBlockState(pos);
		if (newState == oldState) {
			return;
		}
		Player player = context.getPlayer();
		String actor = LogRecorder.actorName(player, "#block");
		String uuid = LogRecorder.actorUuid(player);
		LogRecorder.logBlockPlace(sl, pos, oldState, oldBe, newState, actor, uuid, ActionType.BLOCK_PLACE);
	}
}
