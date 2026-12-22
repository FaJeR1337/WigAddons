package com.wiggox.wigaddons.mixin;

import com.wiggox.wigaddons.MobHighlight;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public class EntityMixin {
	/** The outline colour of the glow: Mob Highlight uses the colour picked for the mob instead of its team's. */
	@Inject(method = "getTeamColor", at = @At("RETURN"), cancellable = true)
	private void wigaddons$glowColour(CallbackInfoReturnable<Integer> cir) {
		int colour = MobHighlight.glowColour((Entity) (Object) this);
		if (colour != 0) {
			cir.setReturnValue(colour & 0xFFFFFF);
		}
	}
}
