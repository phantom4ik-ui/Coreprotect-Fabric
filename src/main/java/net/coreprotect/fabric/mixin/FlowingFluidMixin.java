package net.coreprotect.fabric.mixin;

import net.coreprotect.fabric.hooks.LogRecorder;
import net.coreprotect.fabric.model.ActionType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FlowingFluid.class)
public class FlowingFluidMixin {
	@Unique
	private static final ThreadLocal<BlockEntity> coreprotect$flowBe = new ThreadLocal<>();

	@Inject(method = "spreadTo", at = @At("HEAD"))
	private void coreprotect$beforeFlow(LevelAccessor level, BlockPos pos, BlockState state, Direction direction, FluidState fluidState, CallbackInfo ci) {
		if (level instanceof ServerLevel sl && state != null && !state.isAir() && state.getFluidState().isEmpty()) {
			coreprotect$flowBe.set(sl.getBlockEntity(pos));
		}
	}

	@Inject(method = "spreadTo", at = @At("RETURN"))
	private void coreprotect$afterFlow(LevelAccessor level, BlockPos pos, BlockState state, Direction direction, FluidState fluidState, CallbackInfo ci) {
		BlockEntity be = coreprotect$flowBe.get();
		coreprotect$flowBe.remove();
		if (level instanceof ServerLevel sl && state != null && !state.isAir() && state.getFluidState().isEmpty()) {
			if (sl.getBlockState(pos) != state) {
				String fluidKey = BuiltInRegistries.FLUID.getKey(fluidState.getType()).getPath();
				String actor = fluidKey.contains("lava") ? "#lava" : "#water";
				LogRecorder.logBlockBreak(sl, pos, state, be, actor, null, ActionType.BLOCK_FLOW);
			}
		}
	}
}
