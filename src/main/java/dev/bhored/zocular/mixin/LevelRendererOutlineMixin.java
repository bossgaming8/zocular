package dev.bhored.zocular.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.bhored.zocular.camera.TargetOutline;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelRenderer.class)
public abstract class LevelRendererOutlineMixin {
	/** The RPG view's target is outlined in white, whatever team colour it has. */
	@WrapOperation(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getTeamColor()I"))
	private int zocular$targetOutlineColor(Entity entity, Operation<Integer> original) {
		return TargetOutline.color(entity, original.call(entity));
	}
}
