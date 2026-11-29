package dev.bhored.zocular.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.bhored.zocular.Zoom;
import dev.bhored.zocular.camera.CameraControl;
import dev.bhored.zocular.camera.Cutaway;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public abstract class GameRendererMixin {
	@Shadow
	public abstract boolean isPanoramicMode();

	// Only the world's FOV (the one the FOV slider sets) is changed; the held item keeps vanilla's fixed lens.
	@ModifyReturnValue(method = "getFov", at = @At("RETURN"))
	private double zocular$fov(double fov, @Local(argsOnly = true) boolean useFovSetting) {
		if (!useFovSetting || isPanoramicMode()) {
			return fov;
		}
		float result = CameraControl.get().fov((float) fov) * Zoom.fovScale();
		CameraControl.get().setRenderFov(result);
		return result;
	}

	@Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
	private void zocular$hideHand(CallbackInfo ci) {
		if (Zoom.hidesHand()) {
			ci.cancel();
		}
	}

	// Vanilla bobs and tilts the whole view with the player's steps and hits, even when the camera is somewhere
	// else entirely. On a detached camera that reads as shaking, so it is skipped while Zocular places the camera.
	@Inject(method = "bobView", at = @At("HEAD"), cancellable = true)
	private void zocular$steadyWalk(CallbackInfo ci) {
		if (CameraControl.get().isActive()) {
			ci.cancel();
		}
	}

	@Inject(method = "bobHurt", at = @At("HEAD"), cancellable = true)
	private void zocular$steadyHurt(CallbackInfo ci) {
		if (CameraControl.get().isActive()) {
			ci.cancel();
		}
	}

	// The RPG view's indoor cutaway: the world projection is changed as it is set for the frame. The same matrix
	// then goes on to the level renderer.
	@ModifyArg(method = "renderLevel", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/GameRenderer;resetProjectionMatrix(Lorg/joml/Matrix4f;)V"))
	private Matrix4f zocular$cutaway(Matrix4f projection) {
		double cut = CameraControl.get().rpgCut();
		if (!Double.isNaN(cut)) {
			Camera camera = Minecraft.getInstance().gameRenderer.getMainCamera();
			Cutaway.apply(projection, camera.rotation(), camera.getPosition().y, cut);
		}
		return projection;
	}
}
