package net.coreprotect.fabric.mixin;

import net.coreprotect.fabric.hooks.LogRecorder;
import net.coreprotect.fabric.model.ActionType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FireBlock.class)
public class FireBlockMixin {
	@Unique
	private static final ThreadLocal<BlockState> coreprotect$burnState = new ThreadLocal<>();
	@Unique
	private static final ThreadLocal<BlockEntity> coreprotect$burnBe = new ThreadLocal<>();

	@Inject(method = "checkBurnOut", at = @At("HEAD"))
	private void coreprotect$beforeBurn(Level level, BlockPos pos, int chance, RandomSource random, int age, CallbackInfo ci) {
		if (level instanceof ServerLevel sl) {
			BlockState state = sl.getBlockState(pos);
			if (!state.isAir()) {
				coreprotect$burnState.set(state);
				coreprotect$burnBe.set(sl.getBlockEntity(pos));
			}
		}
	}

	@Inject(method = "checkBurnOut", at = @At("RETURN"))
	private void coreprotect$afterBurn(Level level, BlockPos pos, int chance, RandomSource random, int age, CallbackInfo ci) {
		BlockState before = coreprotect$burnState.get();
		BlockEntity be = coreprotect$burnBe.get();
		coreprotect$burnState.remove();
		coreprotect$burnBe.remove();
		if (before != null && level instanceof ServerLevel sl) {
			if (sl.getBlockState(pos) != before) {
				LogRecorder.logBlockBreak(sl, pos, before, be, "#fire", null, ActionType.BLOCK_BURN);
			}
		}
	}
}
