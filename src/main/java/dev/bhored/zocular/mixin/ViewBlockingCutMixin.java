package dev.bhored.zocular.mixin;

import dev.bhored.zocular.camera.TerrainCut;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.extract.LevelExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Since 26.4 the game darkens the whole screen with a block's texture when the camera, not the player's head, is
 * inside that block. Underground the RPG camera sits up in the ground the view cuts away, so the screen went black
 * over the cave. A block the cut hides isn't there to be inside of, so it doesn't darken the screen.
 */
@Mixin(LevelExtractor.class)
public abstract class ViewBlockingCutMixin {
	@Inject(method = "getViewBlockingState", at = @At("HEAD"), cancellable = true)
	private static void zocular$hiddenViewBlock(LocalPlayer player, Frustum frustum, CallbackInfoReturnable<BlockState> cir) {
		if (TerrainCut.hidesBlock(BlockPos.containing(frustum.getCamX(), frustum.getCamY(), frustum.getCamZ()))) {
			cir.setReturnValue(null);
		}
	}
}
