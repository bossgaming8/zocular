package dev.bhored.zocular.camera;

import dev.bhored.zocular.util.Num;
import dev.bhored.zocular.config.ZocularConfig;
import dev.bhored.zocular.config.ZocularConfig.LeagueCamera;
import dev.bhored.zocular.util.Motion;
import net.minecraft.core.BlockPos;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The overhead (top-down) view, and League mode on top of it. The camera hangs above the player at a fixed angle
 * and the mouse cursor is free.
 *
 * <p>Nothing about interaction is faked: every frame the player is turned to face whatever is under the cursor,
 * so vanilla's own crosshair pick, reach limit and server checks decide what a click does. Movement keys are
 * turned to match the screen in {@code KeyboardInputMixin}.
 *
 * <p>The RPG view is the handheld-game version: north stays at the top of the screen, the cursor stays hidden, the
 * player faces the way they walk and the mouse aims as usual. A roof or a tree between the camera and the player
 * doesn't pull the camera in; only being inside the ground does.
 *
 * <p>League mode adds click-to-walk (the player is steered with ordinary movement input, never moved directly) and
 * three cameras: Follow, Free (pan by pushing the mouse to a screen edge) and Auto-turn (swings round behind the
 * way the player walks).
 */
public final class Overhead {
	public enum Style {
		OVERHEAD, LEAGUE, RPG
	}

	private static final float TURN_STEP = 45.0F;
	private static final float MIN_DISTANCE = 6.0F;
	private static final float MAX_DISTANCE = 64.0F;
	private static final double CURSOR_RANGE = 160.0;
	private static final double EDGE = 0.02;
	private static final long STUCK_MS = 1500L;
	private static final int CEILING_SEARCH = 24;
	private static final long CUT_LINGER_MS = 400L;

	private float yaw;
	private float targetYaw;
	private float distance;
	private float shownDistance;
	private @Nullable Vec3 focus;
	/** Where the focus was headed last frame, so the easing knows how the player moved (see Motion#trail). */
	private @Nullable Vec3 lastTarget;
	private @Nullable Vec3 aimPoint;
	private @Nullable Entity aimEntity;

	private Style style = Style.OVERHEAD;
	private double cutY = Double.NaN;
	private long cutSeen;
	private LeagueCamera camera = LeagueCamera.FOLLOW;
	private boolean recentering;

	private @Nullable Vec3 walkTarget;
	private @Nullable Entity walkEntity;
	private double stopAt;
	private double bestDistance;
	private long lastProgress;

	void start(LocalPlayer player, Style newStyle) {
		if (newStyle == Style.RPG) {
			// North at the top of the screen, like the handheld games.
			targetYaw = 180.0F;
		} else {
			// Start looking the way the player was facing, snapped to the nearest turn step.
			targetYaw = Math.round(player.getYRot() / TURN_STEP) * TURN_STEP;
		}
		yaw = targetYaw;
		cutY = Double.NaN;
		distance = newStyle == Style.RPG ? ZocularConfig.get().rpg.distance : ZocularConfig.get().overhead.distance;
		shownDistance = distance;
		focus = null;
		lastTarget = null;
		aimPoint = null;
		aimEntity = null;
		setStyle(newStyle);
	}

	void setStyle(Style newStyle) {
		style = newStyle;
		camera = ZocularConfig.get().overhead.leagueCamera;
		recentering = false;
		clearWalk();
	}

	public Style style() {
		return style;
	}

	public boolean isLeague() {
		return style == Style.LEAGUE;
	}

	public boolean isRpg() {
		return style == Style.RPG;
	}

	/** The height above which the RPG view hides the world (see {@link TerrainCut}), or NaN when nothing is hidden. */
	public double cutY() {
		return style == Style.RPG ? cutY : Double.NaN;
	}

	/** How far the camera is from the player right now. */
	public float viewDistance() {
		return shownDistance;
	}

	public LeagueCamera camera() {
		return camera;
	}

	/** Moves to the next League camera and remembers it for next time. */
	LeagueCamera cycleCamera() {
		camera = camera.next();
		ZocularConfig.get().overhead.leagueCamera = camera;
		recentering = true;
		return camera;
	}

	/** Brings a Free camera back over the player. */
	public void recenter() {
		recentering = true;
	}

	void turn(int steps) {
		// The RPG view keeps the world square to the screen, so it turns a quarter at a time.
		targetYaw += steps * (style == Style.RPG ? 90.0F : TURN_STEP);
	}

	/** Moves the camera up or down; scrolling up brings it closer. */
	public void scroll(double amount) {
		distance = Num.clamp((float) (distance * Math.pow(1.15, -amount)), MIN_DISTANCE, MAX_DISTANCE);
	}

	public float yaw() {
		return yaw;
	}

	public @Nullable Vec3 aimPoint() {
		return aimPoint;
	}

	/**
	 * @param dt      real seconds since the last frame, for what the player drives (turning, zooming, edge panning)
	 * @param worldDt game seconds since the last frame, for following the player (see CameraControl#worldSeconds)
	 */
	Pose update(Minecraft minecraft, LocalPlayer player, float dt, float worldDt, float partialTicks) {
		ZocularConfig.Overhead config = ZocularConfig.get().overhead;
		boolean rpg = style == Style.RPG;
		boolean league = style == Style.LEAGUE;
		if (league && camera == LeagueCamera.AUTO_TURN) {
			autoTurn(player, dt);
		}
		yaw += (targetYaw - yaw) * (float) Motion.follow(0.12, dt);
		shownDistance += (distance - shownDistance) * (float) Motion.follow(0.1, dt);

		Vec3 target = player.getPosition(partialTicks).add(0.0, 1.0, 0.0);
		Vec3 previousTarget = lastTarget != null ? lastTarget : target;
		lastTarget = target;
		if (focus == null) {
			focus = target;
		} else if (league && camera == LeagueCamera.FREE && !recentering) {
			focus = focus.add(edgePan(minecraft, dt));
		} else {
			focus = Motion.trail(focus, previousTarget, target, recentering || rpg ? 0.12 : 0.06, worldDt);
			if (recentering && focus.distanceTo(target) < 0.25) {
				recentering = false;
			}
		}

		float pitch = rpg ? ZocularConfig.get().rpg.angle : config.angle;
		Vec3 forward = Vec3.directionFromRotation(pitch, yaw);
		Vec3 position = focus.subtract(forward.scale(shownDistance));
		if (rpg) {
			// The RPG camera never moves in. Whatever is in the way (a roof, a floor above, leaves, a hill) is cut
			// away instead, like indoors in the handheld games.
			cutY = cutHeight(player, focus, position);
		} else {
			// Don't put the camera inside a hill or a roof; pull it in towards the focus instead.
			HitResult wall = player.level().clip(new ClipContext(focus, position, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
			if (wall.getType() != HitResult.Type.MISS) {
				position = wall.getLocation().add(forward.scale(0.3));
			}
		}

		if (!rpg) {
			aim(minecraft, player, position, forward, pitch);
		}
		return new Pose(position, yaw, pitch, 0.0F);
	}

	/**
	 * Where to cut the world off: just under the first ceiling above the player (a roof, the floor above, leaves),
	 * or above head height when a hill or a wall stands between the camera and the player. NaN when nothing needs
	 * cutting. A cut stays a moment after it stops being needed, so walking through a doorway doesn't flicker.
	 */
	private double cutHeight(LocalPlayer player, Vec3 focus, Vec3 camera) {
		if (!ZocularConfig.get().rpg.cutaway) {
			return Double.NaN;
		}
		Level level = player.level();
		BlockPos feet = player.blockPosition();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		double wanted = Double.NaN;
		for (int up = 2; up <= CEILING_SEARCH; up++) {
			pos.set(feet.getX(), feet.getY() + up, feet.getZ());
			BlockState state = level.getBlockState(pos);
			if (!state.isAir() && !state.getCollisionShape(level, pos).isEmpty()) {
				wanted = pos.getY() - 0.02;
				break;
			}
		}
		if (Double.isNaN(wanted)) {
			HitResult wall = level.clip(new ClipContext(focus, camera, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
			if (wall.getType() != HitResult.Type.MISS) {
				wanted = player.getY() + 2.6;
			}
		}
		long now = System.currentTimeMillis();
		if (!Double.isNaN(wanted)) {
			cutY = wanted;
			cutSeen = now;
		} else if (now - cutSeen > CUT_LINGER_MS) {
			cutY = Double.NaN;
		}
		return cutY;
	}

	/** Free camera: pushing the mouse against a screen edge slides the camera that way, faster when it is higher. */
	private Vec3 edgePan(Minecraft minecraft, float dt) {
		if (minecraft.gui.screen() != null || !minecraft.isWindowActive()) {
			return Vec3.ZERO;
		}
		double width = minecraft.getWindow().getScreenWidth();
		double height = minecraft.getWindow().getScreenHeight();
		double margin = Math.max(6.0, Math.min(width, height) * EDGE);
		double x = rawMouseX(minecraft);
		double y = rawMouseY(minecraft);
		int sideways = x <= margin ? -1 : x >= width - margin ? 1 : 0;
		int ahead = y <= margin ? 1 : y >= height - margin ? -1 : 0;
		if (sideways == 0 && ahead == 0) {
			return Vec3.ZERO;
		}
		float yawRad = yaw * Mth.DEG_TO_RAD;
		Vec3 up = new Vec3(-Mth.sin(yawRad), 0.0, Mth.cos(yawRad));
		Vec3 right = new Vec3(-Mth.cos(yawRad), 0.0, -Mth.sin(yawRad));
		double speed = shownDistance * 1.2 * dt;
		return up.scale(ahead).add(right.scale(sideways)).normalize().scale(speed);
	}

	/** Auto-turn: while the player walks forwards or sideways on screen, swing the camera round behind them. */
	private void autoTurn(LocalPlayer player, float dt) {
		Vec3 motion = player.getDeltaMovement();
		double speed = Math.sqrt(motion.x * motion.x + motion.z * motion.z);
		if (speed < 0.05) {
			return;
		}
		float heading = (float) (Mth.atan2(-motion.x, motion.z) * Mth.RAD_TO_DEG);
		float offset = Mth.wrapDegrees(heading - targetYaw);
		// Walking towards the camera would spin it round; only follow headings ahead of or beside it.
		if (Math.abs(offset) > 110.0F) {
			return;
		}
		targetYaw += offset * (float) Motion.follow(0.9, dt);
	}

	/** Turns the player towards whatever sits under the mouse cursor. */
	private void aim(Minecraft minecraft, LocalPlayer player, Vec3 cameraPosition, Vec3 forward, float pitch) {
		if (minecraft.gui.screen() != null) {
			return;
		}
		Vec3 ray = cursorRay(minecraft, forward);
		Vec3 end = cameraPosition.add(ray.scale(CURSOR_RANGE));

		Vec3 point;
		BlockHitResult block = player.level().clip(new ClipContext(cameraPosition, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
		Vec3 blockEnd = block.getType() == HitResult.Type.MISS ? end : block.getLocation();
		EntityHitResult entity = ProjectileUtil.getEntityHitResult(player, cameraPosition, blockEnd,
			new AABB(cameraPosition, blockEnd).inflate(1.0), Overhead::targetable, cameraPosition.distanceToSqr(blockEnd));
		aimEntity = entity == null ? null : entity.getEntity();
		if (entity != null) {
			point = entity.getLocation();
		} else if (block.getType() != HitResult.Type.MISS) {
			// Nudge into the block so the player's own look ray lands on this face and not the edge next to it.
			point = block.getLocation().add(ray.scale(0.05));
		} else if (ray.y < -1.0E-3) {
			// Over the void or the sky: aim at the height of the player's feet.
			double t = (player.getY() - cameraPosition.y) / ray.y;
			point = cameraPosition.add(ray.scale(t));
		} else {
			return;
		}
		aimPoint = point;

		Vec3 eye = player.getEyePosition();
		Vec3 look = point.subtract(eye);
		double flat = Math.sqrt(look.x * look.x + look.z * look.z);
		if (flat < 1.0E-4 && Math.abs(look.y) < 1.0E-4) {
			return;
		}
		float wantedYaw = (float) (Mth.atan2(look.z, look.x) * Mth.RAD_TO_DEG) - 90.0F;
		float wantedPitch = (float) -(Mth.atan2(look.y, flat) * Mth.RAD_TO_DEG);
		float newYaw = player.getYRot() + Mth.wrapDegrees(wantedYaw - player.getYRot());
		float newPitch = Num.clamp(wantedPitch, -90.0F, 90.0F);
		player.setYRot(newYaw);
		player.setXRot(newPitch);
		player.yRotO = newYaw;
		player.xRotO = newPitch;
		player.setYHeadRot(newYaw);
	}

	/** The cursor in window pixels (26.4 only exposes it scaled to the GUI). */
	private static double rawMouseX(Minecraft minecraft) {
		var window = minecraft.getWindow();
		return minecraft.mouseHandler.getScaledXPos(window) * window.getScreenWidth() / Math.max(1, window.getGuiScaledWidth());
	}

	private static double rawMouseY(Minecraft minecraft) {
		var window = minecraft.getWindow();
		return minecraft.mouseHandler.getScaledYPos(window) * window.getScreenHeight() / Math.max(1, window.getGuiScaledHeight());
	}

	/** The direction from the camera through the mouse cursor. */
	private static Vec3 cursorRay(Minecraft minecraft, Vec3 forward) {
		double width = minecraft.getWindow().getScreenWidth();
		double height = minecraft.getWindow().getScreenHeight();
		if (width <= 0 || height <= 0) {
			return forward;
		}
		double x = 2.0 * rawMouseX(minecraft) / width - 1.0;
		double y = 1.0 - 2.0 * rawMouseY(minecraft) / height;
		double tan = Math.tan(Math.toRadians(minecraft.gameRenderer.mainCamera().getFov()) / 2.0);
		float yawRad = (float) Mth.atan2(-forward.x, forward.z);
		Vec3 right = new Vec3(-Mth.cos(yawRad), 0.0, -Mth.sin(yawRad));
		Vec3 up = right.cross(forward);
		return forward.add(right.scale(x * tan * width / height)).add(up.scale(y * tan)).normalize();
	}

	private static boolean targetable(Entity entity) {
		return !entity.isSpectator() && entity.isPickable();
	}

	// --- League mode: click to walk -------------------------------------------------------------------------

	/** Right-click: walk to the mob or the spot under the cursor. */
	public void walkToCursor() {
		if (aimEntity != null) {
			walkTo(aimEntity.position(), aimEntity, 1.6);
		} else if (aimPoint != null) {
			walkTo(aimPoint, null, 0.35);
		}
	}

	/** Left-click on something out of reach: walk until it is in reach. */
	public void approachCursor(double reach) {
		if (aimEntity != null) {
			walkTo(aimEntity.position(), aimEntity, Math.max(1.0, reach - 0.8));
		} else if (aimPoint != null) {
			walkTo(aimPoint, null, Math.max(1.0, reach - 0.8));
		}
	}

	private void walkTo(Vec3 point, @Nullable Entity entity, double stopDistance) {
		walkTarget = point;
		walkEntity = entity;
		stopAt = stopDistance;
		bestDistance = Double.MAX_VALUE;
		lastProgress = System.currentTimeMillis();
	}

	public void clearWalk() {
		walkTarget = null;
		walkEntity = null;
	}

	/** Where the player is walking to, for the marker on screen. */
	public @Nullable Vec3 walkMarker() {
		if (walkEntity != null) {
			return walkEntity.isRemoved() ? null : walkEntity.position();
		}
		return walkTarget;
	}

	/**
	 * The movement input that steers the player towards the walk target, in the player's own frame (x = left,
	 * y = forward), or null when there is nowhere to go. Stops on arrival, or when the player has made no progress
	 * for a moment (a wall, a cliff, a fence).
	 */
	public @Nullable Vec2 walkInput(LocalPlayer player) {
		Vec3 target = walkMarker();
		if (target == null) {
			clearWalk();
			return null;
		}
		double dx = target.x - player.getX();
		double dz = target.z - player.getZ();
		double distance = Math.sqrt(dx * dx + dz * dz);
		if (distance <= stopAt) {
			clearWalk();
			return null;
		}
		long now = System.currentTimeMillis();
		if (distance < bestDistance - 0.05) {
			bestDistance = distance;
			lastProgress = now;
		} else if (now - lastProgress > STUCK_MS) {
			clearWalk();
			return null;
		}
		// The world direction turned into the player's frame: the inverse of Entity#getInputVector's rotation.
		float yawRad = player.getYRot() * Mth.DEG_TO_RAD;
		float cos = Mth.cos(yawRad);
		float sin = Mth.sin(yawRad);
		double nx = dx / distance;
		double nz = dz / distance;
		return new Vec2((float) (nx * cos + nz * sin), (float) (nz * cos - nx * sin));
	}
}
