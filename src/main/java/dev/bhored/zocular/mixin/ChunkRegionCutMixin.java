package dev.bhored.zocular.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.bhored.zocular.camera.TerrainCut;
import net.minecraft.core.BlockPos;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.client.renderer.chunk.RenderSectionRegion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Vanilla's chunk builder reads blocks from this snapshot of the world. Blocks the RPG view's cutaway hides read as
 * air, so they are not drawn and the faces of the blocks next to them are; underground, rock the player couldn't see
 * from the cave reads as plain stone. The light it reads comes from {@link TerrainCut#light} too.
 */
@Mixin(RenderSectionRegion.class)
public abstract class ChunkRegionCutMixin implements BlockAndTintGetter {
	@ModifyReturnValue(method = "getBlockState", at = @At("RETURN"))
	private BlockState zocular$cutaway(BlockState original, @Local(argsOnly = true) BlockPos pos) {
		return TerrainCut.drawn(pos.getX(), pos.getY(), pos.getZ(), original);
	}

	@ModifyReturnValue(method = "getFluidState", at = @At("RETURN"))
	private FluidState zocular$cutawayFluid(FluidState original, @Local(argsOnly = true) BlockPos pos) {
		return TerrainCut.hidesFluid(pos.getX(), pos.getY(), pos.getZ()) ? Fluids.EMPTY.defaultFluidState() : original;
	}

	/** Overrides the default, which asks the light engine; the cut's light goes on top of it. */
	@Override
	public int getBrightness(LightLayer layer, BlockPos pos) {
		int real = this.getLightEngine().getLayerListener(layer).getLightValue(pos);
		return TerrainCut.light(layer == LightLayer.SKY, pos.getX(), pos.getY(), pos.getZ(), real);
	}
}
