package net.coreprotect.fabric.mixin;

import net.coreprotect.fabric.hooks.LogRecorder;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public class ServerGamePacketListenerMixin {
	@Shadow
	public ServerPlayer player;

	@Inject(method = "handleChatCommand", at = @At("HEAD"))
	private void coreprotect$logUnsignedCommand(ServerboundChatCommandPacket packet, CallbackInfo ci) {
		if (player != null && packet != null) {
			LogRecorder.logCommand(player, packet.command());
		}
	}

	@Inject(method = "handleSignedChatCommand", at = @At("HEAD"))
	private void coreprotect$logSignedCommand(ServerboundChatCommandSignedPacket packet, CallbackInfo ci) {
		if (player != null && packet != null) {
			LogRecorder.logCommand(player, packet.command());
		}
	}
}
