package dev.bhored.zocular.mixin;

import dev.bhored.zocular.camera.TerrainCut;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Around a room or a cave in the RPG view the rock is not drawn, so nothing hides what goes on inside it any more. A
 * spawner's flames or another player's digging there would float in the sky; they are not made at all.
 */
@Mixin(ParticleEngine.class)
public abstract class ParticleCutMixin {
	@Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
	private void zocular$hiddenParticle(ParticleOptions options, double x, double y, double z, double xd, double yd, double zd,
			CallbackInfoReturnable<Particle> cir) {
		if (TerrainCut.hidesParticle(x, y, z)) {
			cir.setReturnValue(null);
		}
	}
}
