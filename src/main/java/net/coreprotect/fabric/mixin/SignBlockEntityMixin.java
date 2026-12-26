package net.coreprotect.fabric.mixin;

import net.coreprotect.fabric.hooks.LogRecorder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.FilteredText;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignTextSlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.stream.Collectors;

@Mixin(SignBlockEntity.class)
public class SignBlockEntityMixin {
	@Inject(method = "updateSignText", at = @At("RETURN"))
	private void coreprotect$logSignUpdate(Player player, SignTextSlot slot, List<FilteredText> lines, CallbackInfo ci) {
		SignBlockEntity self = (SignBlockEntity) (Object) this;
		if (!(self.getLevel() instanceof ServerLevel sl)) {
			return;
		}
		String joined = lines.stream()
				.map(FilteredText::raw)
				.filter(s -> s != null && !s.isBlank())
				.collect(Collectors.joining(" | "));
		if (joined.isBlank()) {
			joined = "(empty)";
		}
		String side = slot == SignTextSlot.BACK ? "[back] " : "";
		LogRecorder.logSignEdit(sl, self.getBlockPos(), self.getBlockState(), self, player, side + joined);
	}
}
