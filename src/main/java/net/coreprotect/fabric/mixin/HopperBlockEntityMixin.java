package net.coreprotect.fabric.mixin;

import net.coreprotect.fabric.db.SerializationUtil;
import net.coreprotect.fabric.hooks.LogRecorder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(HopperBlockEntity.class)
public class HopperBlockEntityMixin {
	@Unique
	private static final ThreadLocal<ItemStack> coreprotect$preTransferStack = new ThreadLocal<>();

	@Inject(
			method = "addItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/Container;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/core/Direction;)Lnet/minecraft/world/item/ItemStack;",
			at = @At("HEAD")
	)
	private static void coreprotect$beforeHopperAdd(Container source, Container destination, ItemStack stack, Direction direction,
													CallbackInfoReturnable<ItemStack> cir) {
		if (stack != null && !stack.isEmpty()) {
			coreprotect$preTransferStack.set(stack.copy());
		}
	}

	@Inject(
			method = "addItem(Lnet/minecraft/world/Container;Lnet/minecraft/world/Container;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/core/Direction;)Lnet/minecraft/world/item/ItemStack;",
			at = @At("RETURN")
	)
	private static void coreprotect$afterHopperAdd(Container source, Container destination, ItemStack stack, Direction direction,
												   CallbackInfoReturnable<ItemStack> cir) {
		ItemStack before = coreprotect$preTransferStack.get();
		coreprotect$preTransferStack.remove();
		if (before == null || before.isEmpty()) {
			return;
		}
		ItemStack after = cir.getReturnValue();
		int afterCount = (after == null || after.isEmpty()) ? 0 : after.getCount();
		int moved = before.getCount() - afterCount;
		if (moved <= 0) {
			return;
		}
		if (source != null) {
			BlockPos srcPos = LogRecorder.resolveContainerPos(source);
			ServerLevel srcLevel = LogRecorder.resolveContainerLevel(source);
			if (srcPos != null && srcLevel != null) {
				String containerId = SerializationUtil.blockId(srcLevel.getBlockState(srcPos));
				LogRecorder.logContainerTransaction(srcLevel, srcPos, "#hopper", null, before, moved, false, containerId);
			}
		}
		if (destination != null) {
			BlockPos dstPos = LogRecorder.resolveContainerPos(destination);
			ServerLevel dstLevel = LogRecorder.resolveContainerLevel(destination);
			if (dstPos != null && dstLevel != null) {
				String containerId = SerializationUtil.blockId(dstLevel.getBlockState(dstPos));
				LogRecorder.logContainerTransaction(dstLevel, dstPos, "#hopper", null, before, moved, true, containerId);
			}
		}
	}
}
