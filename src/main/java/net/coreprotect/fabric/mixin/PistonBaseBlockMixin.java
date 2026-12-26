package net.coreprotect.fabric.mixin;

import net.coreprotect.fabric.hooks.LogRecorder;
import net.coreprotect.fabric.model.ActionType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

@Mixin(PistonBaseBlock.class)
public class PistonBaseBlockMixin {
	@Unique
	private record MovedBlock(BlockPos from, BlockPos to, BlockState state, boolean destroyed) {
	}

	@Unique
	private static final ThreadLocal<List<MovedBlock>> coreprotect$pistonMoves = new ThreadLocal<>();

	@Inject(method = "moveBlocks", at = @At("HEAD"))
	private void coreprotect$beforePistonMove(Level level, BlockPos pos, Direction direction, boolean extending,
											  CallbackInfoReturnable<Boolean> cir) {
		if (!(level instanceof ServerLevel sl)) {
			return;
		}
		PistonStructureResolver resolver = new PistonStructureResolver(sl, pos, direction, extending);
		if (!resolver.resolve()) {
			return;
		}
		Direction moveDir = extending ? direction : direction.getOpposite();
		List<MovedBlock> list = new ArrayList<>();
		for (BlockPos destroyedPos : resolver.getToDestroy()) {
			BlockState st = sl.getBlockState(destroyedPos);
			if (!st.isAir()) {
				list.add(new MovedBlock(destroyedPos.immutable(), null, st, true));
			}
		}
		for (BlockPos pushedPos : resolver.getToPush()) {
			BlockState st = sl.getBlockState(pushedPos);
			if (!st.isAir()) {
				list.add(new MovedBlock(pushedPos.immutable(), pushedPos.relative(moveDir).immutable(), st, false));
			}
		}
		if (!list.isEmpty()) {
			coreprotect$pistonMoves.set(list);
		}
	}

	@Inject(method = "moveBlocks", at = @At("RETURN"))
	private void coreprotect$afterPistonMove(Level level, BlockPos pos, Direction direction, boolean extending,
											 CallbackInfoReturnable<Boolean> cir) {
		List<MovedBlock> moves = coreprotect$pistonMoves.get();
		coreprotect$pistonMoves.remove();
		if (moves == null || !Boolean.TRUE.equals(cir.getReturnValue()) || !(level instanceof ServerLevel sl)) {
			return;
		}
		for (MovedBlock mb : moves) {
			LogRecorder.logBlockBreak(sl, mb.from(), mb.state(), null, "#piston", null, ActionType.BLOCK_PISTON);
			if (!mb.destroyed() && mb.to() != null) {
				LogRecorder.logBlockPlace(sl, mb.to(), null, null, mb.state(), "#piston", null, ActionType.BLOCK_PISTON);
			}
		}
	}
}
