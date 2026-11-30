package dev.bhored.zocular.mixin;

import dev.bhored.zocular.camera.TerrainCut;
import net.minecraft.client.renderer.WeatherEffectRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WeatherEffectRenderer.class)
public abstract class WeatherEffectRendererMixin {
	/** No rain falling through the dark around a room in the RPG view. */
	@Inject(method = "prepare", at = @At("TAIL"))
	private void zocular$noRainAroundRooms(Vec3 cameraPos, WeatherRenderState renderState, CallbackInfo ci) {
		if (TerrainCut.roomShown()) {
			renderState.rainColumns.clear();
			renderState.snowColumns.clear();
		}
	}
}
