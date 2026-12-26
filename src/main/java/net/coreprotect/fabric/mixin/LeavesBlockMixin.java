package net.coreprotect.fabric.mixin;

import net.coreprotect.fabric.hooks.LogRecorder;
import net.coreprotect.fabric.model.ActionType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LeavesBlock.class)
public abstract class LeavesBlockMixin {
	@Shadow
	protected abstract boolean decaying(BlockState state);

	@Inject(method = "randomTick", at = @At("RETURN"))
	private void coreprotect$logDecay(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
		if (decaying(state) && level.getBlockState(pos).isAir()) {
			LogRecorder.logBlockBreak(level, pos, state, null, "#decay", null, ActionType.BLOCK_DECAY);
		}
	}
}
