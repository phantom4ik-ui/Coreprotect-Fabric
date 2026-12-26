package net.coreprotect.fabric.mixin;

import net.coreprotect.fabric.db.SerializationUtil;
import net.coreprotect.fabric.hooks.LogRecorder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ArmorStand.class)
public class ArmorStandMixin {
	@Inject(method = "interact", at = @At("RETURN"))
	private void coreprotect$logArmorStandInteract(Player player, InteractionHand hand, Vec3 location, CallbackInfoReturnable<InteractionResult> cir) {
		InteractionResult res = cir.getReturnValue();
		if (res == null || !res.consumesAction() || !(player instanceof ServerPlayer sp)) {
			return;
		}
		ArmorStand self = (ArmorStand) (Object) this;
		if (!(self.level() instanceof ServerLevel sl)) {
			return;
		}
		ItemStack held = sp.getItemInHand(hand);
		String detail = held.isEmpty() ? "Took/swapped equipment" : "Equipment (" + SerializationUtil.itemId(held) + ")";
		LogRecorder.logEntityInteract(sl, self, sp, detail);
	}
}
