package dev.bhored.zocular.mixin;

import dev.bhored.zocular.camera.FarView;
import net.minecraft.client.renderer.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
	/**
	 * Fog is measured from the camera, so a camera pulled far back would see the world it is looking at disappear
	 * into it. Push the fog out by however far the camera has moved, so the world around the player looks the same.
	 */
	@ModifyArg(method = "setupFog", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderFogStart(F)V"))
	private static float zocular$farViewFogStart(float start) {
		return start + FarView.extraDistance();
	}

	@ModifyArg(method = "setupFog", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderFogEnd(F)V"))
	private static float zocular$farViewFogEnd(float end) {
		return end + FarView.extraDistance();
	}
}
