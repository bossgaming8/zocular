package dev.bhored.zocular.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.bhored.zocular.camera.TerrainCut;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Chests, beds, signs and modded furniture are drawn apart from the chunk, so the RPG view's cutaway has to deal with
 * them here: the ones on a roof or upper floor it cut away (or outside the room) are hidden with the blocks around
 * them instead of floating in the sky, and the ones in the room get the room's lights like the mobs do. Sodium draws
 * them through this too.
 */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityCutMixin {
	@Inject(method = "render", at = @At("HEAD"), cancellable = true)
	private void zocular$cutaway(BlockEntity blockEntity, float partialTick, PoseStack poseStack,
			MultiBufferSource bufferSource, CallbackInfo ci) {
		if (TerrainCut.hidesBlock(blockEntity.getBlockPos())) {
			ci.cancel();
		}
	}

	@WrapOperation(method = "setupAndRender", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/LevelRenderer;getLightColor(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;)I"))
	private static int zocular$roomLight(BlockAndTintGetter level, BlockPos pos, Operation<Integer> original) {
		return TerrainCut.blockLight(pos, original.call(level, pos));
	}
}
