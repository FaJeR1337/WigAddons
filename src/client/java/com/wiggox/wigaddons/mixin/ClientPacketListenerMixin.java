package com.wiggox.wigaddons.mixin;

import com.wiggox.wigaddons.Runner;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class ClientPacketListenerMixin {
	/** The server sends its tick count every 20 ticks: how fast those arrive is how fast the server is running. */
	@Inject(method = "handleSetTime", at = @At("HEAD"))
	private void wigaddons$serverTime(ClientboundSetTimePacket packet, CallbackInfo ci) {
		Runner.onServerTime(packet.gameTime());
	}

	@Inject(method = "setTitleText", at = @At("HEAD"))
	private void wigaddons$title(ClientboundSetTitleTextPacket packet, CallbackInfo ci) {
		com.wiggox.wigaddons.TinyDancer.onTitle("TITLE", packet.text());
	}

	@Inject(method = "setSubtitleText", at = @At("HEAD"))
	private void wigaddons$subtitle(ClientboundSetSubtitleTextPacket packet, CallbackInfo ci) {
		com.wiggox.wigaddons.TinyDancer.onTitle("SUBTITLE", packet.text());
	}

	@Inject(method = "setActionBarText", at = @At("HEAD"))
	private void wigaddons$actionbar(ClientboundSetActionBarTextPacket packet, CallbackInfo ci) {
		com.wiggox.wigaddons.TinyDancer.onTitle("ACTIONBAR", packet.text());
	}

	/** The server moved the held slot (a macro check, or a warp): that is not the player's own scroll or key. */
	@Inject(method = "handleSetHeldSlot", at = @At("HEAD"))
	private void wigaddons$heldSlot(ClientboundSetHeldSlotPacket packet, CallbackInfo ci) {
		Runner.onServerHeldSlot();
		com.wiggox.wigaddons.BeachBall.onServerHeldSlot();
	}
}
