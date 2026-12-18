package dev.bhored.zocular.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.bhored.zocular.camera.TerrainCut;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Right after the RPG view switches into a room or out of one, vanilla builds the changed chunks on the spot, the way
 * it does with "Chunk Builder: Player Affected" for blocks the player changes, so the room appears in one go. (With
 * Sodium these sections are never built here; Sodium is asked through {@link dev.bhored.zocular.compat.FlawlessFrames}.)
 */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererBuildNowMixin {
	@Unique
	private static final boolean SODIUM = FabricLoader.getInstance().isModLoaded("sodium");

	@WrapOperation(method = "compileSections", require = 0, at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher$RenderSection;rebuildSectionAsync(Lnet/minecraft/client/renderer/chunk/SectionRenderDispatcher;Lnet/minecraft/client/renderer/chunk/RenderRegionCache;)V"))
	private void zocular$buildRoomNow(SectionRenderDispatcher.RenderSection section, SectionRenderDispatcher dispatcher, RenderRegionCache cache,
			Operation<Void> original) {
		if (!SODIUM && TerrainCut.buildNow()) {
			section.compileSync(cache);
		} else {
			original.call(section, dispatcher, cache);
		}
	}
}
