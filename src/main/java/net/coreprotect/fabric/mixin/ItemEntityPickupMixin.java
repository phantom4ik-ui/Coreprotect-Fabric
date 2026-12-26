package net.coreprotect.fabric.mixin;

import net.coreprotect.fabric.hooks.LogRecorder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemEntity.class)
public abstract class ItemEntityPickupMixin {
	@Shadow
	public abstract ItemStack getItem();

	@Unique
	private static final ThreadLocal<ItemStack> coreprotect$prePickup = new ThreadLocal<>();

	@Inject(method = "playerTouch", at = @At("HEAD"))
	private void coreprotect$beforePickup(Player player, CallbackInfo ci) {
		if (player instanceof ServerPlayer) {
			ItemStack st = getItem();
			if (!st.isEmpty()) {
				coreprotect$prePickup.set(st.copy());
			}
		}
	}

	@Inject(method = "playerTouch", at = @At("RETURN"))
	private void coreprotect$afterPickup(Player player, CallbackInfo ci) {
		ItemStack before = coreprotect$prePickup.get();
		coreprotect$prePickup.remove();
		if (before == null || !(player instanceof ServerPlayer sp)) {
			return;
		}
		ItemEntity self = (ItemEntity) (Object) this;
		int remaining = (self.isRemoved() || getItem().isEmpty()) ? 0 : getItem().getCount();
		int picked = before.getCount() - remaining;
		if (picked > 0) {
			LogRecorder.logItemTransfer(sp, self.blockPosition(), before.copyWithCount(picked), true);
		}
	}
}
