package com.wiggox.wigaddons.mixin;

import com.wiggox.wigaddons.Runner;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin extends ClientInput {
	/** After the real keys are read, replaces them with "forward + sprint (+ A or D, + jump)" while a route is running. */
	@Inject(method = "tick", at = @At("TAIL"))
	private void wigaddons$runRoute(CallbackInfo ci) {
		if (Runner.wantsInput()) {
			int strafe = Runner.strafe();
			int forward = Runner.forward();
			this.keyPresses = new Input(forward > 0, forward < 0, strafe > 0, strafe < 0, Runner.wantsJump(), Runner.wantsSneak(), Runner.sprint());
			this.moveVector = strafe == 0 && forward == 0 ? Vec2.ZERO : new Vec2(strafe, forward).normalized();
		}
	}

	/** Tiny Dancer: only the jump and the sneak are taken over; the player's own movement stays. */
	@Inject(method = "tick", at = @At("TAIL"))
	private void wigaddons$tinyDancer(CallbackInfo ci) {
		if (Runner.wantsInput()) {
			return;
		}
		Boolean jump = com.wiggox.wigaddons.TinyDancer.jumpOverride();
		Boolean sneak = com.wiggox.wigaddons.TinyDancer.sneakOverride();
		if (jump != null || sneak != null) {
			Input old = this.keyPresses;
			this.keyPresses = new Input(old.forward(), old.backward(), old.left(), old.right(), jump != null ? jump : old.jump(), sneak != null ? sneak : old.shift(), old.sprint());
		}
	}

	/** Beach ball: the keys are taken over to walk under the ball; a real movement key ends it. */
	@Inject(method = "tick", at = @At("TAIL"))
	private void wigaddons$beachBall(CallbackInfo ci) {
		if (Runner.wantsInput() || !com.wiggox.wigaddons.BeachBall.wantsInput()) {
			return;
		}
		Input real = this.keyPresses;
		if (real.forward() || real.backward() || real.left() || real.right()) {
			com.wiggox.wigaddons.BeachBall.userMoved();
			return;
		}
		int forward = com.wiggox.wigaddons.BeachBall.forward();
		int left = com.wiggox.wigaddons.BeachBall.strafeLeft();
		this.keyPresses = new Input(forward > 0, forward < 0, left > 0, left < 0, real.jump(), real.shift() || com.wiggox.wigaddons.BeachBall.sneak(), com.wiggox.wigaddons.BeachBall.sprint());
		this.moveVector = left == 0 && forward == 0 ? Vec2.ZERO : new Vec2(left, forward).normalized();
	}
}
