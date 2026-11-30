package dev.bhored.zocular.mixin;

import dev.bhored.zocular.camera.TerrainCut;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class WeatherEffectRendererMixin {
	/** No rain falling through the dark around a room in the RPG view. */
	@Inject(method = "renderSnowAndRain", at = @At("HEAD"), cancellable = true)
	private void zocular$noRainAroundRooms(CallbackInfo ci) {
		if (TerrainCut.roomShown()) {
			ci.cancel();
		}
	}
}
