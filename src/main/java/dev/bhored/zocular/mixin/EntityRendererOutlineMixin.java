package dev.bhored.zocular.mixin;

import dev.bhored.zocular.camera.TargetOutline;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityRenderer.class)
public abstract class EntityRendererOutlineMixin {
	/** In the RPG view, what you're aiming at gets a white outline in place of the hidden crosshair. */
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void zocular$targetOutline(Entity entity, EntityRenderState state, float partialTicks, CallbackInfo ci) {
		// Something already glowing keeps its own colour.
		if (state.outlineColor == 0 && TargetOutline.outlines(entity)) {
			state.outlineColor = TargetOutline.WHITE;
		}
	}
}
