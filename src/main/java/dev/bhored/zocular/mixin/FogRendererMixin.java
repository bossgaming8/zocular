package dev.bhored.zocular.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.bhored.zocular.camera.FarView;
import dev.bhored.zocular.camera.TerrainCut;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FogRenderer.class)
public abstract class FogRendererMixin {
	/**
	 * Fog is measured from the camera, so a camera pulled far back would see the world it is looking at disappear
	 * into it. Push the fog out by however far the camera has moved, so the world around the player looks the same.
	 *
	 * <p>Inside a room in the RPG view the fog closes in instead, just past the room's far corner, so the world around
	 * the room fades into the sky and only the room shows, like a house in the handheld games. Underground it closes in
	 * a little way past the player, so the cave melts into the sky around them.
	 *
	 * <p>This runs once the render distance is set, rather than where the method returns: Sodium copies the fog where it returns,
	 * and which of the two went first changed from one launch to the next. When Sodium went first the world around
	 * a room was drawn without the room's fog.
	 */
	@Inject(method = "setupFog", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/fog/FogData;renderDistanceEnd:F",
			opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER))
	private void zocular$farViewFog(CallbackInfoReturnable<FogData> cir, @Local(argsOnly = true) Camera camera, @Local FogData fog) {
		float extra = FarView.extraDistance();
		if (extra > 0.0F) {
			fog.renderDistanceStart += extra;
			fog.renderDistanceEnd += extra;
			fog.environmentalStart += extra;
			fog.environmentalEnd += extra;
			fog.skyEnd += extra;
			fog.cloudEnd += extra;
		}
		float fade = TerrainCut.roomFade();
		if (fade > 0.0F) {
			Vec3 position = camera.position();
			float start = TerrainCut.roomFogStart(position.x, position.y, position.z);
			fog.environmentalStart = Mth.lerp(fade, fog.environmentalStart, start);
			fog.environmentalEnd = Mth.lerp(fade, fog.environmentalEnd, start + TerrainCut.roomFogSpan());
			fog.skyEnd = Mth.lerp(fade, fog.skyEnd, 0.0F);
			fog.cloudEnd = Mth.lerp(fade, fog.cloudEnd, 0.0F);
		}
	}
}
