package dev.bhored.zocular.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.bhored.zocular.camera.TerrainCut;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Entity Culling hides mobs, NPCs and block entities (chests, beds, GeckoLib furniture) that it thinks are behind a
 * wall, by tracing rays from the camera through the world's blocks. The RPG view's cutaway only stops the roof being
 * drawn; the roof is still there in the world, so with the camera above it Entity Culling hid everything in the room.
 * Blocks the cutaway hides now let its rays through, as they do the player's view.
 *
 * <p>{@code Provider} is the class up to Entity Culling 1.11, {@code DirectProvider} (and the unused
 * {@code SimpleCacheProvider}) from 1.12. Only applied when Entity Culling is installed.
 */
@Pseudo
@Mixin(targets = {
	"dev.tr7zw.entityculling.Provider",
	"dev.tr7zw.entityculling.provider.DirectProvider",
	"dev.tr7zw.entityculling.provider.SimpleCacheProvider"
})
public abstract class EntityCullingCutMixin {
	@ModifyReturnValue(method = "isOpaqueFullCube(III)Z", at = @At("RETURN"), require = 0, remap = false)
	private boolean zocular$seeThroughCut(boolean opaque, @Local(argsOnly = true, ordinal = 0) int x,
			@Local(argsOnly = true, ordinal = 1) int y, @Local(argsOnly = true, ordinal = 2) int z) {
		return opaque && !TerrainCut.hides(x, y, z);
	}
}
