package net.coreprotect.fabric.mixin;

import net.coreprotect.fabric.hooks.LogRecorder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
public class ServerPlayerDropMixin {
	@Inject(method = "drop(Lnet/minecraft/world/item/ItemStack;ZLnet/minecraft/util/Prediction;)Lnet/minecraft/world/entity/item/ItemEntity;", at = @At("RETURN"))
	private void coreprotect$logDrop(ItemStack stack, boolean throwRandomly, Prediction prediction, CallbackInfoReturnable<ItemEntity> cir) {
		ItemEntity dropped = cir.getReturnValue();
		if (dropped != null && !dropped.getItem().isEmpty()) {
			ServerPlayer self = (ServerPlayer) (Object) this;
			LogRecorder.logItemTransfer(self, self.blockPosition(), dropped.getItem(), false);
		}
	}
}
