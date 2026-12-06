package dev.bhored.zocular.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.bhored.zocular.camera.TerrainCut;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Chests, beds, signs and modded furniture are drawn apart from the chunk, so the RPG view's cutaway has to deal with
 * them here: the ones on a roof or upper floor it cut away (or outside the room) are hidden with the blocks around
 * them instead of floating in the sky, and the ones in the room get the room's lights like the mobs do. Sodium draws
 * them through this too.
 */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityCutMixin {
	@ModifyReturnValue(method = "tryExtractRenderState", at = @At("RETURN"))
	private @Nullable BlockEntityRenderState zocular$cutaway(@Nullable BlockEntityRenderState state) {
		if (state == null || !TerrainCut.active()) {
			return state;
		}
		if (TerrainCut.hidesBlock(state.blockPos)) {
			return null;
		}
		state.lightCoords = TerrainCut.blockLight(state.blockPos, state.lightCoords);
		return state;
	}
}
