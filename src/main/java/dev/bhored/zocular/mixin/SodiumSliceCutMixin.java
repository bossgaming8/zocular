package dev.bhored.zocular.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.bhored.zocular.camera.TerrainCut;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Sodium builds chunks from its own snapshot of the world, and every block it reads (fluids and neighbours included)
 * goes through this method. Only applied when Sodium is installed.
 */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.world.LevelSlice")
public abstract class SodiumSliceCutMixin {
	@ModifyReturnValue(method = "getBlockState(III)Lnet/minecraft/world/level/block/state/BlockState;", at = @At("RETURN"), require = 0)
	private BlockState zocular$cutaway(BlockState original, @Local(argsOnly = true, ordinal = 0) int x,
			@Local(argsOnly = true, ordinal = 1) int y, @Local(argsOnly = true, ordinal = 2) int z) {
		return TerrainCut.hides(x, y, z) ? Blocks.AIR.defaultBlockState() : original;
	}

	@ModifyReturnValue(method = {"getBrightness", "method_8314"}, at = @At("RETURN"), require = 0)
	private int zocular$cutawayLight(int original, @Local(argsOnly = true) LightLayer layer, @Local(argsOnly = true) BlockPos pos) {
		return TerrainCut.light(layer == LightLayer.SKY, pos.getX(), pos.getY(), pos.getZ(), original);
	}
}
