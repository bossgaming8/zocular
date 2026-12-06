package dev.bhored.zocular.camera;

import dev.bhored.zocular.config.ZocularConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * The RPG view has no crosshair (the game runs in third person underneath), so whatever the player is aiming at gets
 * a white outline instead: the Glowing effect's outline, on the entity vanilla's own crosshair pick found. That pick
 * only finds entities within reach, so the outline also means a click will land.
 */
public final class TargetOutline {
	/** Opaque white, as an outline colour. */
	public static final int WHITE = 0xFFFFFFFF;

	private TargetOutline() {
	}

	/** True when the RPG view should outline this entity right now. */
	public static boolean outlines(Entity entity) {
		Minecraft minecraft = Minecraft.getInstance();
		return entity == minecraft.crosshairPickEntity
			&& minecraft.player != null
			&& ZocularConfig.get().rpg.outline
			&& CameraControl.get().rpgActive()
			// The outline shows through walls and invisibility, so never give away someone who is invisible.
			&& !entity.isInvisibleTo(minecraft.player)
			&& !TerrainCut.hidesEntity(entity);
	}

	/** The outline colour for an entity: white for the RPG view's target, unless it already glows in its own colour. */
	public static int color(Entity entity, int teamColor) {
		return !entity.isCurrentlyGlowing() && outlines(entity) ? WHITE : teamColor;
	}
}
