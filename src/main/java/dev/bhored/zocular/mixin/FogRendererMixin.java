package dev.bhored.zocular.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.shaders.FogShape;
import dev.bhored.zocular.camera.FarView;
import dev.bhored.zocular.camera.TerrainCut;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * Fog is measured from the camera, so a camera pulled far back would see the world it is looking at disappear into
 * it. Push the fog out by however far the camera has moved, so the world around the player looks the same.
 *
 * <p>Inside a room in the RPG view the fog closes in instead, just past the room's far corner, so the world around the
 * room fades into the sky and only the room shows, like a house in the handheld games. Underground it closes in a
 * little way past the player, so the cave melts into the sky around them.
 */
@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
	@ModifyArg(method = "setupFog", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderFogStart(F)V"))
	private static float zocular$farViewFogStart(float start, @Local(argsOnly = true) Camera camera,
			@Local(argsOnly = true) FogRenderer.FogMode mode) {
		start += FarView.extraDistance();
		float fade = TerrainCut.roomFade();
		if (fade <= 0.0F) {
			return start;
		}
		return Mth.lerp(fade, start, mode == FogRenderer.FogMode.FOG_SKY ? 0.0F : roomStart(camera));
	}

	@ModifyArg(method = "setupFog", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderFogEnd(F)V"))
	private static float zocular$farViewFogEnd(float end, @Local(argsOnly = true) Camera camera,
			@Local(argsOnly = true) FogRenderer.FogMode mode) {
		end += FarView.extraDistance();
		float fade = TerrainCut.roomFade();
		if (fade <= 0.0F) {
			return end;
		}
		return Mth.lerp(fade, end, mode == FogRenderer.FogMode.FOG_SKY ? 0.0F : roomStart(camera) + TerrainCut.roomFogSpan());
	}

	/** The room's darkness is measured straight from the camera, not across the ground. */
	@ModifyArg(method = "setupFog", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;setShaderFogShape(Lcom/mojang/blaze3d/shaders/FogShape;)V"))
	private static FogShape zocular$roomFogShape(FogShape shape) {
		return TerrainCut.roomFade() > 0.0F ? FogShape.SPHERE : shape;
	}

	private static float roomStart(Camera camera) {
		Vec3 position = camera.getPosition();
		return TerrainCut.roomFogStart(position.x, position.y, position.z);
	}
}
