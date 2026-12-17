package dev.bhored.zocular.camera;

import dev.bhored.zocular.compat.FlawlessFrames;
import dev.bhored.zocular.config.ZocularConfig;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Arrays;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * The RPG view's cutaway. While it is on, the chunks around the player are rebuilt as if every block from the cut
 * height up were air: the roof, the floor above or the leaves over the player are simply not drawn, and the blocks
 * underneath show their tops, so the cut looks like solid ground rather than a hole into the sky. Nothing in the world
 * changes; only what gets drawn does.
 *
 * <p>Inside a closed room it goes further, like walking into a house in the handheld games: only the room (its floor,
 * walls and furniture) is drawn, open at the front like a doll's house and with the lights on, and everything around
 * it fades into the sky. The room is found by spreading out from the player's feet through open space that has a
 * ceiling, stopping at walls and doorways.
 *
 * <p>Underground the cut would slice the rock flat and show every ore and cave around the player, so there the cave
 * around the player is shown the same way as a room: the open space within reach and the rock touching it, lights on,
 * fading into the sky. With the room view turned off the sliced rock is drawn as one plain stone lid instead. Either
 * way an ore only shows where the player could see it from inside the cave.
 *
 * <p>Minecraft's own chunk builder and Sodium's both ask a snapshot of the world what block is where while they
 * build a chunk; the mixins on those snapshots answer with {@link #drawn}. This class runs on the render thread and on
 * the chunk builder threads, so the cut is one immutable value swapped in whole.
 */
public final class TerrainCut {
	/** How far around the player blocks are hidden. Wider than the RPG camera sees at its default height. */
	public static final int RADIUS = 24;
	/** How far above the cut blocks are hidden; the RPG camera never sits higher than this above the player. */
	private static final int HEIGHT = 80;
	/** How far past the room the world takes to fade into the sky. */
	private static final float FOG_SPAN = 3.0F;

	/** A room is given up on (and the plain cut used) once it reaches this far from the player... */
	private static final int ROOM_REACH = 32;
	/** ...or holds this many open blocks. */
	private static final int ROOM_CELLS = 4000;
	/** How far below the player's feet a room may go (a sunken floor, steps down). */
	private static final int ROOM_DROP = 3;
	/** An open block counts as indoors when something solid is at most this far above it. */
	private static final int CEILING_REACH = 12;
	/** How many open-sky gaps (a missing roof block, a skylight) a room may have and still count as closed. */
	private static final int MAX_OPENINGS = 8;
	/** The room is looked for again this often, and whenever the player moves to another block. */
	private static final long RESCAN_NANOS = 1_000_000_000L;
	/** After a block in the room or cave changes, it is looked for again, but no more often than this. */
	private static final long CHANGE_RESCAN_NANOS = 150_000_000L;
	private static final float FADE_SECONDS = 0.25F;
	/** Extra reach given to a room's hidden area, so small changes to the room don't rebuild all of it. */
	private static final int ROOM_SLACK = 6;
	private static final int MAX_ROOM_RADIUS = 64;
	/** Inside a room the lights are on: at least this much block light, and full daylight from the sky. */
	private static final int ROOM_LAMP = 13;

	/** Underground, the cave is shown out to this far around the player... */
	private static final int CAVE_RADIUS = 14;
	/** ...and this far below their feet. */
	private static final int CAVE_DROP = 6;
	/** A bigger cave than this is cut short around the player. */
	private static final int CAVE_CELLS = 12000;
	/** The cave is looked for again once the player is this many blocks from where it was last looked for. */
	private static final int CAVE_STEP = 3;
	/**
	 * The cave fades into the sky from this far past the player, as seen from the camera, and is gone this much
	 * further out, so the far side of a big cave melts away instead of ending at a hard edge.
	 */
	private static final float CAVE_FOG_START = 5.0F;
	private static final float CAVE_FOG_SPAN = 7.0F;
	/** Extra reach given to the cave's hidden area, so walking about doesn't rebuild all of it. */
	private static final int CAVE_SLACK = 8;
	/**
	 * For this many frames after the view switches into a room or out of one, chunk rebuilds are finished before the
	 * frame is drawn, so the room appears (or goes) in one go instead of over several frames.
	 */
	/** How far up {@link #ceiling} looks for a room's ceiling, as far as the RPG view looks for its own. */
	private static final int CEILING_SEARCH = 24;
	private static final int BUILD_NOW_FRAMES = 4;
	/** How far around the player the rock just under the cut is sampled, to tell a cave from a house or a tree. */
	private static final int ROCK_REACH = 16;
	/** A cave's cut has no top: everything in its hidden area that isn't the cave is hidden, the ceiling included. */
	private static final int NO_TOP = Integer.MAX_VALUE;

	private static final Direction[] DIRECTIONS = Direction.values();
	private static final byte CELL = 1;
	private static final byte CLOSED = 2;
	/** Modded ores, through the tag mods share. */
	private static final TagKey<Block> COMMON_ORES = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath("c", "ores"));

	/**
	 * A closed room, or the cave around the player: the blocks to keep drawing (the open space and everything touching
	 * it) and their bounds. A cave also has {@code edge}, the kept blocks that only touch the open space at an edge or
	 * a corner. The player can't see those from inside, so an ore there is drawn as plain rock. {@code top} is the
	 * height the room is cut off at: the ceiling over the room, also when the player is still in its doorway.
	 */
	private record Room(LongOpenHashSet keep, @Nullable LongOpenHashSet edge, int minX, int minY, int minZ, int maxX,
			int maxY, int maxZ, boolean cave, int top) {
		boolean near(int x, int y, int z, int margin) {
			return x >= minX - margin && x <= maxX + margin && y >= minY - margin && y <= maxY + margin
				&& z >= minZ - margin && z <= maxZ + margin;
		}
	}

	/**
	 * Blocks within {@code radiusSq} of (x, z) and between minY and maxY are hidden: all of them from {@code top} up,
	 * and below that, everything but the room's or the cave's blocks when there is one. With a {@code lid} (underground
	 * with the room view off) the layer just under the cut is drawn as plain rock, except where the cave around the
	 * player is.
	 */
	private record Cut(int x, int z, int minY, int maxY, int radiusSq, int top, @Nullable Room room, @Nullable Room lid,
			BlockState rock, BlockState deepRock) {
		boolean sameArea(Cut other) {
			return x == other.x && z == other.z && minY == other.minY && maxY == other.maxY && radiusSq == other.radiusSq
				&& top == other.top;
		}

		boolean contains(int x, int y, int z) {
			if (y < minY || y > maxY) {
				return false;
			}
			int dx = x - this.x;
			int dz = z - this.z;
			return dx * dx + dz * dz <= radiusSq;
		}

		/** The plain rock to draw at this height: deepslate deep down in the overworld. */
		BlockState rockAt(int y) {
			return y < 0 ? deepRock : rock;
		}

		/** True where the stone lid is drawn: the layer just under the cut, outside the cave around the player. */
		boolean lidded(int x, int y, int z) {
			return lid != null && y == top - 1 && contains(x, y, z)
				&& (!lid.near(x, y, z, 0) || !lid.keep.contains(BlockPos.asLong(x, y, z)));
		}
	}

	private static volatile @Nullable Cut current;

	// Render thread only.
	private static @Nullable Room shownRoom;
	private static float fade;
	private static float fogDistance;
	private static int buildNowFrames;
	private static long changedAt;
	private static @Nullable BlockPos scannedFeet;
	private static int scannedTop;
	private static int scannedFacing;
	private static long scannedAt;
	private static @Nullable Room scannedRoom;
	private static @Nullable BlockPos caveFeet;
	private static int caveTop;
	private static int caveFacing;
	private static long caveAt;
	private static @Nullable Room caveRoom;
	private static boolean underground;

	private TerrainCut() {
	}

	/** True when the block at this position should be drawn as air. */
	public static boolean hides(int x, int y, int z) {
		Cut cut = current;
		if (cut == null || !cut.contains(x, y, z)) {
			return false;
		}
		Room room = cut.room;
		return y >= cut.top || room != null && !room.keep.contains(BlockPos.asLong(x, y, z));
	}

	/**
	 * The block a chunk build should draw at this position: air where the cut hides it, plain rock for the stone lid
	 * and for an ore the player couldn't see from inside the cave, and otherwise the real block. Called for every block
	 * a chunk build reads.
	 */
	public static BlockState drawn(int x, int y, int z, BlockState real) {
		Cut cut = current;
		if (cut == null || !cut.contains(x, y, z)) {
			return real;
		}
		if (y >= cut.top) {
			return Blocks.AIR.defaultBlockState();
		}
		Room room = cut.room;
		if (room != null) {
			long pos = BlockPos.asLong(x, y, z);
			if (!room.keep.contains(pos)) {
				// The bottom of a room's hidden area is a plain rock floor, so looking down past the room never shows
				// a slice through the ground with its ores and caves.
				return y == cut.minY && !room.cave ? cut.rockAt(y) : Blocks.AIR.defaultBlockState();
			}
			return hiddenOre(room, pos, real) ? cut.rockAt(y) : real;
		}
		Room lid = cut.lid;
		if (lid == null) {
			return real;
		}
		boolean near = lid.near(x, y, z, 0);
		long pos = BlockPos.asLong(x, y, z);
		if (y == cut.top - 1 && (!near || !lid.keep.contains(pos))) {
			return cut.rockAt(y);
		}
		return near && hiddenOre(lid, pos, real) ? cut.rockAt(y) : real;
	}

	/** An ore in the cave's rock that only touches the open space at an edge or a corner. */
	private static boolean hiddenOre(Room room, long pos, BlockState real) {
		return room.edge != null && room.edge.contains(pos) && isOre(real);
	}

	/** Ores, vanilla's and modded ones, and the raw ore blocks that show where an ore vein runs. */
	private static boolean isOre(BlockState state) {
		return state.is(BlockTags.COAL_ORES) || state.is(BlockTags.IRON_ORES) || state.is(BlockTags.COPPER_ORES)
			|| state.is(BlockTags.GOLD_ORES) || state.is(BlockTags.REDSTONE_ORES) || state.is(BlockTags.LAPIS_ORES)
			|| state.is(BlockTags.DIAMOND_ORES) || state.is(BlockTags.EMERALD_ORES) || state.is(Blocks.NETHER_QUARTZ_ORE)
			|| state.is(COMMON_ORES) || state.is(Blocks.ANCIENT_DEBRIS) || state.is(Blocks.RAW_IRON_BLOCK)
			|| state.is(Blocks.RAW_COPPER_BLOCK) || state.is(Blocks.RAW_GOLD_BLOCK);
	}

	/** True where a chunk build should find no water or lava: hidden blocks, and the stone lid. */
	public static boolean hidesFluid(int x, int y, int z) {
		Cut cut = current;
		return hides(x, y, z) || cut != null && cut.lidded(x, y, z);
	}

	/**
	 * The light a chunk build should see at this position. Where the cut hides blocks there is open sky, so the tops
	 * left showing are lit like the ground outside instead of sitting in the ceiling's shadow. Inside a room or the cave
	 * around the player the lights are on, day or night.
	 */
	public static int light(boolean sky, int x, int y, int z, int real) {
		Cut cut = current;
		if (cut == null || !cut.contains(x, y, z)) {
			return real;
		}
		if (cut.room == null) {
			return sky && y >= cut.top ? 15 : real;
		}
		if (sky) {
			return 15;
		}
		return y < cut.top && cut.room.keep.contains(BlockPos.asLong(x, y, z)) ? Math.max(real, ROOM_LAMP) : real;
	}

	/** An entity's packed light, brightened the same way as the room it stands in. */
	public static int entityLight(Entity entity, int packed) {
		return packedLight(entity.getBlockX(), entity.getBlockY(), entity.getBlockZ(), packed);
	}

	/** The packed light of a block drawn apart from the chunk (a chest, a bed, modded furniture), lit like the room. */
	public static int blockLight(BlockPos pos, int packed) {
		return packedLight(pos.getX(), pos.getY(), pos.getZ(), packed);
	}

	private static int packedLight(int x, int y, int z, int packed) {
		Cut cut = current;
		if (cut == null || cut.room == null) {
			return packed;
		}
		int block = light(false, x, y, z, (packed >> 4) & 15);
		int sky = light(true, x, y, z, (packed >> 20) & 15);
		return block << 4 | sky << 20;
	}

	/** True for a block drawn apart from the chunk that sits where the cutaway hides the blocks, or in the stone lid. */
	public static boolean hidesBlock(BlockPos pos) {
		return covered(pos.getX(), pos.getY(), pos.getZ());
	}

	private static boolean covered(int x, int y, int z) {
		Cut cut = current;
		return hides(x, y, z) || cut != null && cut.lidded(x, y, z);
	}

	public static boolean active() {
		return current != null;
	}

	/** True while only a room, or the cave around the player, is drawn. */
	public static boolean roomShown() {
		Cut cut = current;
		return cut != null && cut.room != null;
	}

	/** True while only the cave around the player is drawn. */
	public static boolean caveShown() {
		Cut cut = current;
		return cut != null && cut.room != null && cut.room.cave;
	}

	/** True while the sliced rock is drawn as a plain stone lid. */
	public static boolean lidShown() {
		Cut cut = current;
		return cut != null && cut.lid != null;
	}

	/** True for an entity standing somewhere the cutaway hides (on the roof, outside the room). Never the player. */
	public static boolean hidesEntity(Entity entity) {
		if (current == null) {
			return false;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (entity == minecraft.player || entity == minecraft.getCameraEntity() || entity.hasPassenger(minecraft.player)) {
			return false;
		}
		return covered(entity.getBlockX(), entity.getBlockY(), entity.getBlockZ());
	}

	/**
	 * True for a particle that would start somewhere the room or cave view hides, like a spawner's flames in the rock
	 * around a cave. Particles in the sky above a room (fireworks) still show.
	 */
	public static boolean hidesParticle(double x, double y, double z) {
		Cut cut = current;
		if (cut == null || cut.room == null && cut.lid == null) {
			return false;
		}
		int blockY = Mth.floor(y);
		if (blockY >= cut.top) {
			return false;
		}
		return covered(Mth.floor(x), blockY, Mth.floor(z));
	}

	/**
	 * True for the few frames after the view switched into a room or out of one: the chunks it rebuilds should be
	 * built before the frame is drawn, not in the background. Otherwise the old and the new cut show side by side for a
	 * few frames: roofs and walls half cut, the ground around the house half gone.
	 */
	public static boolean buildNow() {
		return buildNowFrames > 0;
	}

	/** How far the world around a room has faded into the sky: 0 not at all, 1 fully. */
	public static float roomFade() {
		return fade;
	}

	/**
	 * Where the fade into the sky starts, measured from the camera: just past the room's farthest corner, or for a
	 * cave a little way past the player.
	 */
	public static float roomFogStart(double cameraX, double cameraY, double cameraZ) {
		Room room = shownRoom;
		if (room == null) {
			return 0.0F;
		}
		if (room.cave) {
			return fogDistance + CAVE_FOG_START;
		}
		double far = 0.0;
		for (int corner = 0; corner < 8; corner++) {
			double dx = ((corner & 1) == 0 ? room.minX : room.maxX + 1) - cameraX;
			double dy = ((corner & 2) == 0 ? room.minY : room.maxY + 1) - cameraY;
			double dz = ((corner & 4) == 0 ? room.minZ : room.maxZ + 1) - cameraZ;
			far = Math.max(far, dx * dx + dy * dy + dz * dz);
		}
		return (float) Math.sqrt(far);
	}

	/** How far past {@link #roomFogStart} the world takes to fade into the sky. */
	public static float roomFogSpan() {
		Room room = shownRoom;
		return room != null && room.cave ? CAVE_FOG_SPAN : FOG_SPAN;
	}

	/** A block was placed, broken or opened: if it is in or next to the room or cave being shown, look again soon. */
	public static void blockChanged(BlockPos pos) {
		Cut cut = current;
		Room room = cut == null ? null : cut.room != null ? cut.room : cut.lid;
		if (room != null && room.near(pos.getX(), pos.getY(), pos.getZ(), 2)) {
			changedAt = System.nanoTime();
		}
	}

	/**
	 * Moves the cut to where it should be this frame: from {@code cutY} up, around {@code center}, or nowhere when
	 * {@code cutY} is NaN. The plain cut is centred on the middle of the player's chunk section, so it only moves, and
	 * the chunks only rebuild, when the player crosses into another section or the ceiling height changes. A room's
	 * cut stays put while the player walks around inside it, and a cave's while they stay near where it was set.
	 *
	 * @param viewDistance how far the camera is from the player
	 * @param pitch        how steeply the camera looks down, in degrees
	 * @param yaw          which way the camera faces, in degrees
	 * @param dt           seconds since the last frame, on the camera's clock
	 */
	public static void update(Minecraft minecraft, double cutY, @Nullable Entity center, float viewDistance, float pitch, float yaw,
			float dt) {
		long now = System.nanoTime();
		fogDistance = viewDistance;
		if (buildNowFrames > 0) {
			buildNowFrames--;
		}

		Cut old = current;
		Cut wanted = null;
		if (!Double.isNaN(cutY) && center != null && minecraft.level != null) {
			Level level = minecraft.level;
			int top = Mth.ceil(cutY);
			int facing = facing(yaw);
			boolean rooms = ZocularConfig.get().rpg.rooms;
			BlockPos feet = center.blockPosition();
			DimensionType type = level.dimensionType();
			BlockState rock = (type.hasCeiling() ? Blocks.NETHERRACK : type.hasSkyLight() ? Blocks.STONE : Blocks.END_STONE).defaultBlockState();
			BlockState deepRock = type.hasSkyLight() && !type.hasCeiling() ? Blocks.DEEPSLATE.defaultBlockState() : rock;
			Room room = rooms ? roomAround(level, feet, top, facing, center.getDirection(), now) : null;
			if (room != null) {
				wanted = roomCut(room, room.top(), viewDistance, pitch, rock, deepRock);
			} else {
				Room cave = caveAround(level, feet, top, facing, now);
				if (cave != null && rooms) {
					wanted = caveCut(minecraft, cave, center, viewDistance, pitch, yaw, rock, deepRock);
				} else {
					int x = SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(center.getBlockX())) + 8;
					int z = SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(center.getBlockZ())) + 8;
					// A stone lid is the layer just under the cut, so the area reaches one block lower.
					int bottom = cave != null ? top - 1 : top;
					wanted = new Cut(x, z, bottom, top + HEIGHT, RADIUS * RADIUS, top, null, cave, rock, deepRock);
				}
			}
			if (wanted.room != null && old != null && old.room != null && covers(old, wanted)) {
				wanted = new Cut(old.x, old.z, old.minY, old.maxY, old.radiusSq, old.top, wanted.room, null, rock, deepRock);
			}
		} else {
			scannedFeet = null;
			scannedRoom = null;
			caveFeet = null;
			caveRoom = null;
			underground = false;
		}

		if (wanted != null && wanted.room != null) {
			shownRoom = wanted.room;
		}
		if (houseRoom(wanted)) {
			// Into a house room the world around it goes at once, in the same frame as the room appears: fading the
			// fog in over a moment showed the ground under the room, sliced through, until the fog caught up.
			fade = 1.0F;
		} else {
			fade = Mth.approach(fade, wanted != null && wanted.room != null ? 1.0F : 0.0F, dt / FADE_SECONDS);
		}
		if (fade == 0.0F && (wanted == null || wanted.room == null)) {
			shownRoom = null;
		}

		if (Objects.equals(old, wanted)) {
			return;
		}
		current = wanted;
		Room before = old == null ? null : old.room != null ? old.room : old.lid;
		Room after = wanted == null ? null : wanted.room != null ? wanted.room : wanted.lid;
		if (before != null && after != null && old.sameArea(wanted) && (old.room != null) == (wanted.room != null)) {
			rebuildChanges(minecraft, before, after);
		} else {
			rebuild(minecraft, old);
			rebuild(minecraft, wanted);
			if (houseRoom(old) || houseRoom(wanted)) {
				// Into a room or out of one: the whole area around the room changes at once, so build it before the
				// next frames are drawn. Caves are left to rebuild in the background, as walking through one moves the
				// cut every few steps.
				buildNowFrames = BUILD_NOW_FRAMES;
			}
		}
		FlawlessFrames.set(buildNowFrames > 0);
	}

	/** True when the cut shows a room of a building (not a cave). */
	private static boolean houseRoom(@Nullable Cut cut) {
		return cut != null && cut.room != null && !cut.room.cave;
	}

	/**
	 * The hidden area around a room. Everything the camera can see that is nearer than the fade has to be hidden, so
	 * the area reaches as far past the room as the fade does from the camera, and that far down too.
	 */
	private static Cut roomCut(Room room, int top, float viewDistance, float pitch, BlockState rock, BlockState deepRock) {
		double across = viewDistance * Math.cos(Math.toRadians(pitch));
		double up = viewDistance * Math.sin(Math.toRadians(pitch));
		int x = (room.minX + room.maxX + 1) >> 1;
		int z = (room.minZ + room.maxZ + 1) >> 1;
		double size = Math.hypot(room.maxX - room.minX + 1, room.maxZ - room.minZ + 1);
		double faded = Math.hypot(across + size, up + 1 + ROOM_DROP) + FOG_SPAN;
		int radius = (int) Math.min(MAX_ROOM_RADIUS, Math.ceil(across + size / 2 + faded) + ROOM_SLACK);
		int depth = (int) Mth.clamp(Math.ceil(faded - up), 4.0, 48.0) + 2;
		return new Cut(x, z, room.minY - depth, top + HEIGHT, radius * radius, top, room, null, rock, deepRock);
	}

	/**
	 * The hidden area around the cave. A cave fades out close to the player, so instead of a wide circle this is
	 * worked out from what the camera can actually see before everything has faded: the corners and edges of its view,
	 * out to where the fade ends. A bit wider for sprinting, which widens the view, plus room to walk about.
	 */
	private static Cut caveCut(Minecraft minecraft, Room cave, Entity center, float viewDistance, float pitch, float yaw,
			BlockState rock, BlockState deepRock) {
		Vec3 forward = Vec3.directionFromRotation(pitch, yaw);
		Vec3 camera = center.position().add(0.0, 1.0, 0.0).subtract(forward.scale(viewDistance));
		float turn = yaw * Mth.DEG_TO_RAD;
		Vec3 right = new Vec3(Mth.cos(turn), 0.0, Mth.sin(turn));
		Vec3 up = right.cross(forward).normalize();
		double tall = Math.tan(Math.toRadians(ZocularConfig.get().rpg.fov) / 2.0) * 1.2;
		int width = minecraft.getWindow().getWidth();
		int height = Math.max(1, minecraft.getWindow().getHeight());
		double wide = tall * Math.max(1.0, width / (double) height);
		double far = viewDistance + CAVE_FOG_START + CAVE_FOG_SPAN;
		int x = center.getBlockX();
		int z = center.getBlockZ();
		double reach = Math.hypot(camera.x - x - 0.5, camera.z - z - 0.5);
		double low = camera.y;
		double high = camera.y;
		for (int across = -2; across <= 2; across++) {
			for (int down = -2; down <= 2; down++) {
				Vec3 ray = forward.add(right.scale(across * wide / 2.0)).add(up.scale(down * tall / 2.0)).normalize();
				Vec3 end = camera.add(ray.scale(far));
				reach = Math.max(reach, Math.hypot(end.x - x - 0.5, end.z - z - 0.5));
				low = Math.min(low, end.y);
				high = Math.max(high, end.y);
			}
		}
		for (int corner = 0; corner < 4; corner++) {
			double dx = ((corner & 1) == 0 ? cave.minX : cave.maxX + 1) - x - 0.5;
			double dz = ((corner & 2) == 0 ? cave.minZ : cave.maxZ + 1) - z - 0.5;
			reach = Math.max(reach, Math.hypot(dx, dz));
		}
		int radius = (int) Math.min(MAX_ROOM_RADIUS, Math.ceil(reach) + 2 + CAVE_SLACK);
		int minY = Math.min(Mth.floor(low), cave.minY) - 2 - CAVE_SLACK / 2;
		int maxY = Math.max(Mth.ceil(high), cave.maxY) + 2 + CAVE_SLACK / 2;
		return new Cut(x, z, minY, maxY, radius * radius, NO_TOP, cave, null, rock, deepRock);
	}

	/** True when the old cut's hidden area already holds everything the new one needs to hide. */
	private static boolean covers(Cut old, Cut wanted) {
		if (old.top != wanted.top || old.minY > wanted.minY || old.maxY < wanted.maxY) {
			return false;
		}
		int slack = wanted.top == NO_TOP ? CAVE_SLACK : ROOM_SLACK;
		double apart = Math.hypot(old.x - wanted.x, old.z - wanted.z);
		return apart + Math.sqrt(wanted.radiusSq) - slack <= Math.sqrt(old.radiusSq);
	}

	/** The side of the room the camera is on, from its yaw: 0 south, 1 west, 2 north, 3 east. */
	private static int facing(float yaw) {
		return Math.floorMod(Math.round(yaw / 90.0F) + 2, 4);
	}

	/** True when a block in the room or cave changed since it was last looked for, and it's been long enough. */
	private static boolean changedSince(long scanned, long now) {
		return changedAt > scanned && now - scanned >= CHANGE_RESCAN_NANOS;
	}

	/**
	 * The room the player is in, looked for again when they move to another block, the cut moves, the camera turns
	 * to another side, a block in it changes or a second passes.
	 */
	private static @Nullable Room roomAround(Level level, BlockPos feet, int top, int facing, Direction heading, long now) {
		if (feet.equals(scannedFeet) && top == scannedTop && facing == scannedFacing && now - scannedAt < RESCAN_NANOS
				&& !changedSince(scannedAt, now)) {
			return scannedRoom;
		}
		Room room = findRoom(level, feet, top, facing, heading);
		if (room != null && scannedRoom != null && room.equals(scannedRoom)) {
			room = scannedRoom;
		}
		scannedFeet = feet.immutable();
		scannedTop = top;
		scannedFacing = facing;
		scannedAt = now;
		scannedRoom = room;
		return room;
	}

	/**
	 * The cave around the player when they are underground, or null. Looked for again when they get a few blocks
	 * from where it was last looked for, the cut moves, the camera turns to another side, a block in it changes or a
	 * second passes.
	 */
	private static @Nullable Room caveAround(Level level, BlockPos feet, int top, int facing, long now) {
		boolean moved = caveFeet == null || Math.abs(feet.getX() - caveFeet.getX()) >= CAVE_STEP
			|| Math.abs(feet.getZ() - caveFeet.getZ()) >= CAVE_STEP || Math.abs(feet.getY() - caveFeet.getY()) >= 2;
		if (!moved && top == caveTop && facing == caveFacing && now - caveAt < RESCAN_NANOS && !changedSince(caveAt, now)) {
			return caveRoom;
		}
		underground = underground(level, feet, top, underground);
		Room cave = underground ? findCave(level, feet, top, facing) : null;
		if (cave != null && caveRoom != null && cave.equals(caveRoom)) {
			cave = caveRoom;
		}
		caveFeet = feet.immutable();
		caveTop = top;
		caveFacing = facing;
		caveAt = now;
		caveRoom = cave;
		return cave;
	}

	/**
	 * True when the cut goes through rock: no daylight reaches where the player stands (always so in the Nether), and
	 * most of the layer the cut would leave showing is solid. Once underground it takes a little more light or a little
	 * less rock to count as out again, so the view doesn't flick back and forth at a cave mouth.
	 */
	private static boolean underground(Level level, BlockPos feet, int top, boolean was) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		if (level.dimensionType().hasSkyLight()
				&& level.getBrightness(LightLayer.SKY, pos.set(feet.getX(), feet.getY() + 1, feet.getZ())) > (was ? 9 : 7)) {
			return false;
		}
		int solid = 0;
		int samples = 0;
		for (int dx = -ROCK_REACH; dx <= ROCK_REACH; dx += 2) {
			for (int dz = -ROCK_REACH; dz <= ROCK_REACH; dz += 2) {
				if (dx * dx + dz * dz > ROCK_REACH * ROCK_REACH) {
					continue;
				}
				samples++;
				if (level.getBlockState(pos.set(feet.getX() + dx, top - 1, feet.getZ() + dz)).isSolidRender(level, pos)) {
					solid++;
				}
			}
		}
		return solid * 20 >= samples * (was ? 7 : 10);
	}

	/**
	 * The cave around the player: spreads out from their feet through open blocks below the cut, out to
	 * {@link #CAVE_RADIUS} around them and {@link #CAVE_DROP} below, and keeps those and the rock touching them. Unlike a
	 * room it needs no walls or ceiling; it is just cut short where it reaches too far. The rock between the camera and
	 * the cave is left out, the same open front as a room.
	 */
	private static @Nullable Room findCave(Level level, BlockPos feet, int top, int facing) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		int sx = feet.getX();
		int sy = feet.getY();
		int sz = feet.getZ();
		if (!open(level, pos.set(sx, sy, sz))) {
			sy++; // Standing in soul sand or on a path block: start from head height.
			if (!open(level, pos.set(sx, sy, sz))) {
				return null;
			}
		}
		int bottom = feet.getY() - CAVE_DROP;
		if (sy >= top) {
			return null;
		}
		// A grid around the player with a spare block on every side, so the rock touching the cave fits in it too.
		int size = 2 * CAVE_RADIUS + 3;
		int ox = sx - CAVE_RADIUS - 1;
		int oy = bottom - 1;
		int oz = sz - CAVE_RADIUS - 1;
		int layer = size * size;
		int length = layer * (top - oy + 1);
		byte[] grid = new byte[length];
		int[] cells = new int[CAVE_CELLS];
		int count = 0;
		int start = ((sy - oy) * size + (sz - oz)) * size + (sx - ox);
		grid[start] = CELL;
		cells[count++] = start;
		for (int head = 0; head < count; head++) {
			int cell = cells[head];
			int gx = cell % size;
			int gz = cell / size % size;
			int gy = cell / layer;
			for (Direction direction : DIRECTIONS) {
				int nx = gx + direction.getStepX();
				int ny = gy + direction.getStepY();
				int nz = gz + direction.getStepZ();
				int y = ny + oy;
				int dx = nx + ox - sx;
				int dz = nz + oz - sz;
				if (y < bottom || y >= top || dx * dx + dz * dz > CAVE_RADIUS * CAVE_RADIUS) {
					continue;
				}
				int next = (ny * size + nz) * size + nx;
				if (grid[next] != 0) {
					continue;
				}
				if (count == CAVE_CELLS || !open(level, pos.set(nx + ox, y, nz + oz))) {
					grid[next] = CLOSED;
					continue;
				}
				grid[next] = CELL;
				cells[count++] = next;
			}
		}

		// The rock touching the open space at a face, which the player can see from inside...
		boolean[] face = new boolean[length];
		// ...and at a face, an edge or a corner: spread one block along x, then z, then y.
		boolean[] spreadX = new boolean[length];
		for (int i = 0; i < count; i++) {
			int cell = cells[i];
			face[cell] = face[cell - 1] = face[cell + 1] = true;
			face[cell - size] = face[cell + size] = true;
			face[cell - layer] = face[cell + layer] = true;
			spreadX[cell - 1] = spreadX[cell] = spreadX[cell + 1] = true;
		}
		boolean[] spreadZ = new boolean[length];
		for (int i = 0; i < length; i++) {
			if (spreadX[i]) {
				spreadZ[i - size] = spreadZ[i] = spreadZ[i + size] = true;
			}
		}
		boolean[] near = new boolean[length];
		for (int i = 0; i < length; i++) {
			if (spreadZ[i]) {
				near[i - layer] = near[i] = near[i + layer] = true;
			}
		}

		// The open front: along each line running towards the camera, find the cave's last open block. Rock is dropped
		// only when it is past that on its own line and on the lines either side, so the wall facing the camera goes
		// but a side wall stays when a tunnel branches off further back.
		int[] front = new int[size];
		Arrays.fill(front, Integer.MIN_VALUE);
		for (int i = 0; i < count; i++) {
			int cell = cells[i];
			int gx = cell % size;
			int gz = cell / size % size;
			int line = (facing & 1) == 0 ? gx : gz;
			front[line] = Math.max(front[line], gridDepth(gx, gz, facing));
		}
		int[] reach = new int[size];
		for (int line = 0; line < size; line++) {
			reach[line] = Math.max(front[line], Math.max(line > 0 ? front[line - 1] : Integer.MIN_VALUE,
				line < size - 1 ? front[line + 1] : Integer.MIN_VALUE));
		}

		LongOpenHashSet keep = new LongOpenHashSet(count * 2);
		LongOpenHashSet edge = new LongOpenHashSet();
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
		for (int i = 0; i < length; i++) {
			if (!near[i]) {
				continue;
			}
			int gx = i % size;
			int gz = i / size % size;
			int y = i / layer + oy;
			int line = (facing & 1) == 0 ? gx : gz;
			if (y >= top || reach[line] != Integer.MIN_VALUE && gridDepth(gx, gz, facing) > reach[line]) {
				continue;
			}
			int x = gx + ox;
			int z = gz + oz;
			long block = BlockPos.asLong(x, y, z);
			keep.add(block);
			if (!face[i]) {
				edge.add(block);
			}
			minX = Math.min(minX, x);
			minY = Math.min(minY, y);
			minZ = Math.min(minZ, z);
			maxX = Math.max(maxX, x);
			maxY = Math.max(maxY, y);
			maxZ = Math.max(maxZ, z);
		}
		return new Room(keep, edge, minX, minY, minZ, maxX, maxY, maxZ, true, top);
	}

	/** How far towards the camera a spot in the cave's grid is. */
	private static int gridDepth(int gx, int gz, int facing) {
		return switch (facing) {
			case 0 -> gz;
			case 1 -> -gx;
			case 2 -> -gz;
			default -> gx;
		};
	}

	/**
	 * Spreads out from the player's feet through open blocks below the cut that have a ceiling. It stops at walls,
	 * and at doorways: from a block squeezed between two walls it only carries on into other squeezed blocks, so it
	 * follows a corridor but doesn't spill out of a door into the street. Null when the space is too big, or open to
	 * the sky in too many places, to be a room.
	 *
	 * <p>The wall between the camera and the room is left out, like the open front of a doll's house, so the whole
	 * floor shows.
	 *
	 * <p>In a doorway, or in the door itself (an open door counts as a wall), the room is the one the doorway leads
	 * into, looked for first on the side the player is heading. So the room shows as the player steps through the door,
	 * rather than the plain cut flashing up in the doorway on the way in and out.
	 */
	private static @Nullable Room findRoom(Level level, BlockPos feet, int top, int facing, Direction heading) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		boolean indoors = open(level, pos.set(feet)) && covered(level, pos, feet.getX(), feet.getY(), feet.getZ());
		if (indoors && !squeezed(level, pos, feet.getX(), feet.getY(), feet.getZ())) {
			return spreadRoom(level, feet, feet, top, facing);
		}
		if (heading.getAxis().isHorizontal()) {
			for (Direction side : new Direction[] {heading, heading.getOpposite(), heading.getClockWise(), heading.getCounterClockWise()}) {
				BlockPos next = feet.relative(side);
				if (open(level, pos.set(next)) && covered(level, pos, next.getX(), next.getY(), next.getZ())) {
					Room room = spreadRoom(level, next, feet, ceiling(level, next, top), facing);
					if (room != null) {
						return room;
					}
				}
			}
		}
		return indoors ? spreadRoom(level, feet, feet, top, facing) : null;
	}

	/**
	 * Where the room is cut off when looked for from {@code inside}, a block next to the doorway: just under the first
	 * ceiling over it, found the same way as the RPG view's own cut. In a doorway the player's own cut is the lintel,
	 * which would cut the room lower than it is once they step in. Without a ceiling there, {@code top}.
	 */
	private static int ceiling(Level level, BlockPos inside, int top) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int up = 2; up <= CEILING_SEARCH; up++) {
			pos.set(inside.getX(), inside.getY() + up, inside.getZ());
			BlockState state = level.getBlockState(pos);
			if (!state.isAir() && !state.getCollisionShape(level, pos).isEmpty()) {
				return pos.getY();
			}
		}
		return top;
	}

	/** Spreads out from {@code from} to find the room; see {@link #findRoom}. Reach is measured from the player's feet. */
	private static @Nullable Room spreadRoom(Level level, BlockPos from, BlockPos feet, int top, int facing) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		int bottom = feet.getY() - ROOM_DROP;
		long start = from.asLong();
		LongOpenHashSet seen = new LongOpenHashSet();
		LongOpenHashSet cells = new LongOpenHashSet();
		LongOpenHashSet wide = new LongOpenHashSet();
		LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
		seen.add(start);
		cells.add(start);
		queue.enqueue(start);
		int openings = 0;
		while (!queue.isEmpty()) {
			long cell = queue.dequeueLong();
			int x = BlockPos.getX(cell);
			int y = BlockPos.getY(cell);
			int z = BlockPos.getZ(cell);
			boolean squeezed = cell != start && squeezed(level, pos, x, y, z);
			if (!squeezed) {
				wide.add(cell);
			}
			for (Direction direction : DIRECTIONS) {
				int nx = x + direction.getStepX();
				int ny = y + direction.getStepY();
				int nz = z + direction.getStepZ();
				long next = BlockPos.asLong(nx, ny, nz);
				if (ny < bottom || ny >= top || seen.contains(next)) {
					continue;
				}
				if (!open(level, pos.set(nx, ny, nz))) {
					seen.add(next);
					continue;
				}
				if (squeezed && direction.getAxis().isHorizontal() && !squeezed(level, pos, nx, ny, nz)) {
					continue; // Not marked seen: a way in from inside the room may still reach it.
				}
				seen.add(next);
				if (Math.abs(nx - feet.getX()) > ROOM_REACH || Math.abs(nz - feet.getZ()) > ROOM_REACH || cells.size() >= ROOM_CELLS) {
					return null;
				}
				if (!covered(level, pos, nx, ny, nz)) {
					if (++openings > MAX_OPENINGS) {
						return null;
					}
					continue;
				}
				cells.add(next);
				queue.enqueue(next);
			}
		}
		if (openings * 16 > cells.size()) {
			return null;
		}

		LongOpenHashSet keep = new LongOpenHashSet(cells.size() * 4);
		for (LongIterator it = cells.iterator(); it.hasNext(); ) {
			long cell = it.nextLong();
			for (int dx = -1; dx <= 1; dx++) {
				for (int dy = -1; dy <= 1; dy++) {
					for (int dz = -1; dz <= 1; dz++) {
						keep.add(BlockPos.offset(cell, dx, dy, dz));
					}
				}
			}
		}

		// The open front: along each line running towards the camera, drop everything past the last open block of
		// the room proper (a doorway or a corridor doesn't count), so the near wall goes but furniture against it stays.
		Int2IntOpenHashMap front = new Int2IntOpenHashMap();
		for (LongIterator it = wide.iterator(); it.hasNext(); ) {
			long cell = it.nextLong();
			int line = line(cell, facing);
			int depth = depth(cell, facing);
			if (!front.containsKey(line) || depth > front.get(line)) {
				front.put(line, depth);
			}
		}
		keep.removeIf((long block) -> {
			int line = line(block, facing);
			return front.containsKey(line) && depth(block, facing) > front.get(line);
		});

		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
		for (LongIterator it = keep.iterator(); it.hasNext(); ) {
			long block = it.nextLong();
			int x = BlockPos.getX(block);
			int y = BlockPos.getY(block);
			int z = BlockPos.getZ(block);
			minX = Math.min(minX, x);
			minY = Math.min(minY, y);
			minZ = Math.min(minZ, z);
			maxX = Math.max(maxX, x);
			maxY = Math.max(maxY, Math.min(y, top - 1));
			maxZ = Math.max(maxZ, z);
		}
		return new Room(keep, null, minX, minY, minZ, maxX, maxY, maxZ, false, top);
	}

	/** Which line running towards the camera a block is on. */
	private static int line(long block, int facing) {
		return (facing & 1) == 0 ? BlockPos.getX(block) : BlockPos.getZ(block);
	}

	/** How far towards the camera a block is along its line. */
	private static int depth(long block, int facing) {
		return switch (facing) {
			case 0 -> BlockPos.getZ(block);
			case 1 -> -BlockPos.getX(block);
			case 2 -> -BlockPos.getZ(block);
			default -> BlockPos.getX(block);
		};
	}

	/** Air, or low enough to walk over (carpet, a bottom slab, a pressure plate). */
	private static boolean open(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) {
			return true;
		}
		VoxelShape shape = state.getCollisionShape(level, pos);
		return shape.isEmpty() || shape.max(Direction.Axis.Y) <= 0.5;
	}

	/** Walled in on both sides, east and west or north and south: a doorway or a corridor. */
	private static boolean squeezed(Level level, BlockPos.MutableBlockPos pos, int x, int y, int z) {
		return !open(level, pos.set(x - 1, y, z)) && !open(level, pos.set(x + 1, y, z))
			|| !open(level, pos.set(x, y, z - 1)) && !open(level, pos.set(x, y, z + 1));
	}

	/** Something solid not far overhead. */
	private static boolean covered(Level level, BlockPos.MutableBlockPos pos, int x, int y, int z) {
		for (int up = 1; up <= CEILING_REACH; up++) {
			pos.set(x, y + up, z);
			if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	/** Rebuilds every chunk section the cut touches, plus the one under it whose top faces change. */
	private static void rebuild(Minecraft minecraft, @Nullable Cut cut) {
		if (cut == null || minecraft.level == null) {
			return;
		}
		int reach = Mth.ceil(Math.sqrt(cut.radiusSq)) + 1;
		int minX = SectionPos.blockToSectionCoord(cut.x - reach);
		int maxX = SectionPos.blockToSectionCoord(cut.x + reach);
		int minZ = SectionPos.blockToSectionCoord(cut.z - reach);
		int maxZ = SectionPos.blockToSectionCoord(cut.z + reach);
		int minY = SectionPos.blockToSectionCoord(cut.minY - 1);
		int maxY = SectionPos.blockToSectionCoord(cut.maxY + 1);
		markDirty(minecraft, minX, minY, minZ, maxX, maxY, maxZ);
	}

	/**
	 * Same area, slightly different room or cave (a block placed, a door opened, a few steps along a tunnel): only
	 * rebuild around what changed.
	 */
	private static void rebuildChanges(Minecraft minecraft, Room old, Room wanted) {
		if (minecraft.level == null) {
			return;
		}
		LongOpenHashSet sections = new LongOpenHashSet();
		changedSections(sections, old.keep, wanted.keep);
		changedSections(sections, wanted.keep, old.keep);
		if (old.edge != null && wanted.edge != null) {
			changedSections(sections, old.edge, wanted.edge);
			changedSections(sections, wanted.edge, old.edge);
		}
		for (LongIterator it = sections.iterator(); it.hasNext(); ) {
			long section = it.nextLong();
			int x = SectionPos.x(section);
			int y = SectionPos.y(section);
			int z = SectionPos.z(section);
			markDirty(minecraft, x, y, z, x, y, z);
		}
	}

	private static void changedSections(LongOpenHashSet sections, LongOpenHashSet from, LongOpenHashSet to) {
		for (LongIterator it = from.iterator(); it.hasNext(); ) {
			long pos = it.nextLong();
			if (to.contains(pos)) {
				continue;
			}
			int x = BlockPos.getX(pos);
			int y = BlockPos.getY(pos);
			int z = BlockPos.getZ(pos);
			for (Direction direction : DIRECTIONS) {
				sections.add(SectionPos.asLong(SectionPos.blockToSectionCoord(x + direction.getStepX()),
					SectionPos.blockToSectionCoord(y + direction.getStepY()), SectionPos.blockToSectionCoord(z + direction.getStepZ())));
			}
		}
	}

	private static void markDirty(Minecraft minecraft, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
		minecraft.levelRenderer.setBlocksDirty(minX << 4, minY << 4, minZ << 4, (maxX << 4) + 15, (maxY << 4) + 15, (maxZ << 4) + 15);
	}
}
