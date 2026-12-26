package net.coreprotect.fabric.mixin;

import net.coreprotect.fabric.CoreProtectFabric;
import net.coreprotect.fabric.hooks.LogRecorder;
import net.coreprotect.fabric.model.ActionType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BucketItem.class)
public class BucketItemMixin {
	@Shadow
	@Final
	protected Fluid content;

	@Unique
	private static final ThreadLocal<BlockState> coreprotect$preBucketState = new ThreadLocal<>();

	@Inject(method = "emptyContents", at = @At("HEAD"))
	private void coreprotect$beforeEmpty(LivingEntity user, Level level, BlockPos pos, BlockHitResult hitResult,
										 CallbackInfoReturnable<Boolean> cir) {
		if (level instanceof ServerLevel sl) {
			coreprotect$preBucketState.set(sl.getBlockState(pos));
		}
	}

	@Inject(method = "emptyContents", at = @At("RETURN"))
	private void coreprotect$afterEmpty(LivingEntity user, Level level, BlockPos pos, BlockHitResult hitResult,
										CallbackInfoReturnable<Boolean> cir) {
		BlockState oldState = coreprotect$preBucketState.get();
		coreprotect$preBucketState.remove();
		if (Boolean.TRUE.equals(cir.getReturnValue()) && level instanceof ServerLevel sl) {
			if (CoreProtectFabric.getConfig() != null && !CoreProtectFabric.getConfig().logBuckets) {
				return;
			}
			BlockState newState = sl.getBlockState(pos);
			LogRecorder.logBlockPlace(
					sl,
					pos,
					oldState,
					null,
					newState,
					LogRecorder.actorName(user, "#bucket"),
					LogRecorder.actorUuid(user),
					ActionType.BLOCK_PLACE
			);
		}
	}
}
