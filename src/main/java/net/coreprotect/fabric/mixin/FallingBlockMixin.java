package net.coreprotect.fabric.mixin;

import net.coreprotect.fabric.hooks.LogRecorder;
import net.coreprotect.fabric.model.ActionType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FallingBlock.class)
public class FallingBlockMixin {
	@Unique
	private static final ThreadLocal<BlockEntity> coreprotect$fallBe = new ThreadLocal<>();

	@Inject(method = "tick", at = @At("HEAD"))
	private void coreprotect$beforeFall(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
		if (FallingBlock.isFree(level.getBlockState(pos.below())) && pos.getY() >= level.getMinY()) {
			coreprotect$fallBe.set(level.getBlockEntity(pos));
		}
	}

	@Inject(method = "tick", at = @At("RETURN"))
	private void coreprotect$afterFall(BlockState state, ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
		BlockEntity be = coreprotect$fallBe.get();
		coreprotect$fallBe.remove();
		if (level.getBlockState(pos).isAir() && !state.isAir()) {
			LogRecorder.logBlockBreak(level, pos, state, be, "#gravity", null, ActionType.BLOCK_FALL);
		}
	}
}
