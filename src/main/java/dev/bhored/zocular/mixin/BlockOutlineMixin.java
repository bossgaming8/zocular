package dev.bhored.zocular.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.bhored.zocular.camera.TerrainCut;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class BlockOutlineMixin {
	/** No outline floating in the air around a block the RPG view's cutaway hides. */
	@Inject(method = "submitBlockOutline", at = @At("HEAD"), cancellable = true)
	private void zocular$hiddenBlock(CallbackInfo ci, @Local(argsOnly = true) LevelRenderState levelRenderState) {
		BlockOutlineRenderState state = levelRenderState.blockOutlineRenderState;
		if (state != null) {
			BlockPos pos = state.pos();
			if (TerrainCut.hides(pos.getX(), pos.getY(), pos.getZ())) {
				ci.cancel();
			}
		}
	}
}
