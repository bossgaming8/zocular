package dev.bhored.zocular.mixin;

import dev.bhored.zocular.camera.TerrainCut;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A block mined, placed or opened in the room or cave the RPG view shows is looked at again straight away, so digging
 * along a tunnel shows the rock behind instead of a hole into the sky. A block broken somewhere the view hides, like
 * another player mining in the rock around a cave, leaves no crumbs floating in the sky.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelCutMixin {
	@Inject(method = "sendBlockUpdated", at = @At("HEAD"))
	private void zocular$blockChanged(BlockPos pos, BlockState oldState, BlockState newState, int flags, CallbackInfo ci) {
		if (oldState != newState) {
			TerrainCut.blockChanged(pos);
		}
	}

	@Inject(method = "addDestroyBlockEffect", at = @At("HEAD"), cancellable = true)
	private void zocular$hiddenBreak(BlockPos pos, BlockState state, CallbackInfo ci) {
		if (TerrainCut.hidesParticle(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)) {
			ci.cancel();
		}
	}
}
