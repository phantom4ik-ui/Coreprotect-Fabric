package net.coreprotect.fabric.mixin;

import net.coreprotect.fabric.hooks.LogRecorder;
import net.coreprotect.fabric.model.ActionType;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(ServerExplosion.class)
public abstract class ServerExplosionMixin {
	@Shadow
	@Final
	private ServerLevel level;

	@Shadow
	public abstract LivingEntity getIndirectSourceEntity();

	@Shadow
	public abstract Entity getDirectSourceEntity();

	@Inject(method = "interactWithBlocks", at = @At("HEAD"))
	private void coreprotect$logExplosionBlocks(List<BlockPos> positions, CallbackInfo ci) {
		if (level == null || positions == null || positions.isEmpty()) {
			return;
		}
		LivingEntity indirect = getIndirectSourceEntity();
		Entity direct = getDirectSourceEntity();
		Entity cause = indirect != null ? indirect : direct;
		String actor = LogRecorder.actorName(cause, "#explosion");
		String uuid = LogRecorder.actorUuid(cause);

		for (BlockPos pos : positions) {
			BlockState state = level.getBlockState(pos);
			if (!state.isAir()) {
				BlockEntity be = level.getBlockEntity(pos);
				LogRecorder.logBlockBreak(level, pos, state, be, actor, uuid, ActionType.BLOCK_EXPLODE);
			}
		}
	}
}
