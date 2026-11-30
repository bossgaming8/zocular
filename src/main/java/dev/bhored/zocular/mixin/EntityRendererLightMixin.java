package dev.bhored.zocular.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.bhored.zocular.camera.TerrainCut;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EntityRenderer.class)
public abstract class EntityRendererLightMixin {
	/** Inside a room in the RPG view the lights are on, for the player and mobs as well as the room. */
	@ModifyReturnValue(method = "getPackedLightCoords", at = @At("RETURN"))
	private int zocular$roomLight(int original, @Local(argsOnly = true) Entity entity) {
		return TerrainCut.entityLight(entity, original);
	}
}
