package dev.bhored.zocular.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.bhored.zocular.camera.TerrainCut;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherMixin {
	/** The RPG view's cutaway hides mobs standing on the roof it cut away, or outside the room the player is in. */
	@ModifyReturnValue(method = "shouldRender", at = @At("RETURN"))
	private boolean zocular$cutaway(boolean original, @Local(argsOnly = true) Entity entity) {
		return original && !TerrainCut.hidesEntity(entity);
	}
}
