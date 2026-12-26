package net.coreprotect.fabric.mixin;

import net.coreprotect.fabric.db.SerializationUtil;
import net.coreprotect.fabric.hooks.LogRecorder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemFrame.class)
public abstract class ItemFrameMixin {
	@Shadow
	public abstract ItemStack getItem();

	@Unique
	private static final ThreadLocal<ItemStack> coreprotect$preFrameItem = new ThreadLocal<>();

	@Inject(method = "interact", at = @At("HEAD"))
	private void coreprotect$beforeFrameInteract(Player player, InteractionHand hand, Vec3 location, CallbackInfoReturnable<InteractionResult> cir) {
		if (player instanceof ServerPlayer) {
			coreprotect$preFrameItem.set(getItem().copy());
		}
	}

	@Inject(method = "interact", at = @At("RETURN"))
	private void coreprotect$afterFrameInteract(Player player, InteractionHand hand, Vec3 location, CallbackInfoReturnable<InteractionResult> cir) {
		ItemStack before = coreprotect$preFrameItem.get();
		coreprotect$preFrameItem.remove();
		if (before == null || !(player instanceof ServerPlayer sp)) {
			return;
		}
		ItemFrame self = (ItemFrame) (Object) this;
		if (!(self.level() instanceof ServerLevel sl)) {
			return;
		}
		ItemStack after = getItem();
		if (before.isEmpty() && !after.isEmpty()) {
			LogRecorder.logEntityInteract(sl, self, sp, "Placed " + SerializationUtil.itemId(after));
		} else if (!after.isEmpty()) {
			LogRecorder.logEntityInteract(sl, self, sp, "Rotated " + SerializationUtil.itemId(after));
		}
	}

	@Inject(method = "dropItem(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"))
	private void coreprotect$logFrameDrop(ServerLevel level, Entity entity, CallbackInfo ci) {
		ItemFrame self = (ItemFrame) (Object) this;
		ItemStack current = getItem();
		if (!current.isEmpty() && entity instanceof ServerPlayer sp) {
			LogRecorder.logEntityInteract(level, self, sp, "Removed " + SerializationUtil.itemId(current));
		}
	}
}
