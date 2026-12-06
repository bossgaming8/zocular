package dev.bhored.zocular.camera;

import dev.bhored.zocular.config.ZocularConfig;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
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
 * <p>Minecraft's own chunk builder and Sodium's both ask a snapshot of the world what block is where while they
 * build a chunk; the mixins on those snapshots answer air for any block {@link #hides} says to hide. This class runs
 * on the render thread and on the chunk builder threads, so the cut is one immutable value swapped in whole.
 */
public final class TerrainCut {
	/** How far around the player blocks are hidden. Wider than the RPG camera sees at its default height. */
	public static final int RADIUS = 24;
	/** How far above the cut blocks are hidden; the RPG camera never sits higher than this above the player. */
	private static final int HEIGHT = 80;
	/** How far past the room the world takes to fade into the sky. */
	public static final float FOG_SPAN = 3.0F;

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
	private static final float FADE_SECONDS = 0.25F;
	/** Extra reach given to a room's hidden area, so small changes to the room don't rebuild all of it. */
	private static final int ROOM_SLACK = 6;
	private static final int MAX_ROOM_RADIUS = 64;
	/** Inside a room the lights are on: at least this much block light, and full daylight from the sky. */
	private static final int ROOM_LAMP = 13;


	/** A closed room: the blocks to keep drawing (the open space and everything touching it) and their bounds. */
	private record Room(LongOpenHashSet keep, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
	}

	/**
	 * Blocks within {@code radiusSq} of (x, z) and between minY and maxY are hidden: all of them from {@code top} up,
	 * and below that, everything but the room's blocks when there is a room.
	 */
	private record Cut(int x, int z, int minY, int maxY, int radiusSq, int top, @Nullable Room room) {
		boolean sameArea(Cut other) {
			return x == other.x && z == other.z && minY == other.minY && maxY == other.maxY && radiusSq == other.radiusSq
				&& top == other.top;
		}
	}

	private static volatile @Nullable Cut current;

	// Render thread only.
	private static @Nullable Room shownRoom;
	private static float fade;
	private static long lastUpdate;
	private static @Nullable BlockPos scannedFeet;
	private static int scannedTop;
	private static int scannedFacing;
	private static long scannedAt;
	private static @Nullable Room scannedRoom;

	private TerrainCut() {
	}

	/** True when the block at this position should be drawn as air. Called for every block a chunk build reads. */
	public static boolean hides(int x, int y, int z) {
		Cut cut = current;
		if (cut == null || y < cut.minY || y > cut.maxY) {
			return false;
		}
		int dx = x - cut.x;
		int dz = z - cut.z;
		if (dx * dx + dz * dz > cut.radiusSq) {
			return false;
		}
		Room room = cut.room;
		return room == null || y >= cut.top || !room.keep.contains(BlockPos.asLong(x, y, z));
	}

	/**
	 * The light a chunk build should see at this position. Where the cut hides blocks there is open sky, so the tops
	 * left showing are lit like the ground outside instead of sitting in the ceiling's shadow. Inside a room the lights
	 * are on, day or night.
	 */
	public static int light(boolean sky, int x, int y, int z, int real) {
		Cut cut = current;
		if (cut == null || y < cut.minY || y > cut.maxY) {
			return real;
		}
		int dx = x - cut.x;
		int dz = z - cut.z;
		if (dx * dx + dz * dz > cut.radiusSq) {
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

	/** True for a block drawn apart from the chunk that sits where the cutaway hides the blocks. */
	public static boolean hidesBlock(BlockPos pos) {
		return hides(pos.getX(), pos.getY(), pos.getZ());
	}

	public static boolean active() {
		return current != null;
	}

	/** True while the player is in a closed room and only the room is drawn. */
	public static boolean roomShown() {
		Cut cut = current;
		return cut != null && cut.room != null;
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
		return hides(entity.getBlockX(), entity.getBlockY(), entity.getBlockZ());
	}

	/** How far the world around a room has faded into the sky: 0 not at all, 1 fully. */
	public static float roomFade() {
		return fade;
	}

	/** Where the fade into the sky starts, measured from the camera: just past the room's farthest corner. */
	public static float roomFogStart(double cameraX, double cameraY, double cameraZ) {
		Room room = shownRoom;
		if (room == null) {
			return 0.0F;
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

	/**
	 * Moves the cut to where it should be this frame: from {@code cutY} up, around {@code center}, or nowhere when
	 * {@code cutY} is NaN. The plain cut is centred on the middle of the player's chunk section, so it only moves, and
	 * the chunks only rebuild, when the player crosses into another section or the ceiling height changes. A room's
	 * cut stays put while the player walks around inside it.
	 *
	 * @param viewDistance how far the camera is from the player
	 * @param pitch        how steeply the camera looks down, in degrees
	 * @param yaw          which way the camera faces, in degrees
	 */
	public static void update(Minecraft minecraft, double cutY, @Nullable Entity center, float viewDistance, float pitch, float yaw) {
		long now = System.nanoTime();
		float dt = lastUpdate == 0L ? 0.0F : Math.min((now - lastUpdate) / 1.0E9F, 0.1F);
		lastUpdate = now;

		Cut old = current;
		Cut wanted = null;
		if (!Double.isNaN(cutY) && center != null && minecraft.level != null) {
			int top = Mth.ceil(cutY);
			Room room = ZocularConfig.get().rpg.rooms ? roomAround(minecraft.level, center.blockPosition(), top, facing(yaw), now) : null;
			if (room != null) {
				wanted = roomCut(room, top, viewDistance, pitch);
				if (old != null && old.room != null && covers(old, wanted)) {
					wanted = new Cut(old.x, old.z, old.minY, old.maxY, old.radiusSq, old.top, room);
				}
			} else {
				int x = SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(center.getBlockX())) + 8;
				int z = SectionPos.sectionToBlockCoord(SectionPos.blockToSectionCoord(center.getBlockZ())) + 8;
				wanted = new Cut(x, z, top, top + HEIGHT, RADIUS * RADIUS, top, null);
			}
		} else {
			scannedFeet = null;
			scannedRoom = null;
		}

		if (wanted != null && wanted.room != null) {
			shownRoom = wanted.room;
		}
		fade = Mth.approach(fade, wanted != null && wanted.room != null ? 1.0F : 0.0F, dt / FADE_SECONDS);
		if (fade == 0.0F && (wanted == null || wanted.room == null)) {
			shownRoom = null;
		}

		if (Objects.equals(old, wanted)) {
			return;
		}
		current = wanted;
		if (old != null && wanted != null && old.room != null && wanted.room != null && old.sameArea(wanted)) {
			rebuildChanges(minecraft, old.room, wanted.room);
		} else {
			rebuild(minecraft, old);
			rebuild(minecraft, wanted);
		}
	}

	/**
	 * The hidden area around a room. Everything the camera can see that is nearer than the fade has to be hidden, so
	 * the area reaches as far past the room as the fade does from the camera, and that far down too.
	 */
	private static Cut roomCut(Room room, int top, float viewDistance, float pitch) {
		double across = viewDistance * Math.cos(Math.toRadians(pitch));
		double up = viewDistance * Math.sin(Math.toRadians(pitch));
		int x = (room.minX + room.maxX + 1) >> 1;
		int z = (room.minZ + room.maxZ + 1) >> 1;
		double size = Math.hypot(room.maxX - room.minX + 1, room.maxZ - room.minZ + 1);
		double faded = Math.hypot(across + size, up + 1 + ROOM_DROP) + FOG_SPAN;
		int radius = (int) Math.min(MAX_ROOM_RADIUS, Math.ceil(across + size / 2 + faded) + ROOM_SLACK);
		int depth = (int) Mth.clamp(Math.ceil(faded - up), 4.0, 48.0) + 2;
		return new Cut(x, z, room.minY - depth, top + HEIGHT, radius * radius, top, room);
	}

	/** True when the old cut's hidden area already holds everything the new one needs to hide. */
	private static boolean covers(Cut old, Cut wanted) {
		if (old.top != wanted.top || old.minY > wanted.minY || old.maxY < wanted.maxY) {
			return false;
		}
		double apart = Math.hypot(old.x - wanted.x, old.z - wanted.z);
		return apart + Math.sqrt(wanted.radiusSq) - ROOM_SLACK <= Math.sqrt(old.radiusSq);
	}

	/** The side of the room the camera is on, from its yaw: 0 south, 1 west, 2 north, 3 east. */
	private static int facing(float yaw) {
		return Math.floorMod(Math.round(yaw / 90.0F) + 2, 4);
	}

	/**
	 * The room the player is in, looked for again when they move to another block, the cut moves, the camera turns
	 * to another side, or a second passes.
	 */
	private static @Nullable Room roomAround(Level level, BlockPos feet, int top, int facing, long now) {
		if (feet.equals(scannedFeet) && top == scannedTop && facing == scannedFacing && now - scannedAt < RESCAN_NANOS) {
			return scannedRoom;
		}
		Room room = findRoom(level, feet, top, facing);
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
	 * Spreads out from the player's feet through open blocks below the cut that have a ceiling. It stops at walls,
	 * and at doorways: from a block squeezed between two walls it only carries on into other squeezed blocks, so it
	 * follows a corridor but doesn't spill out of a door into the street. Null when the space is too big, or open to
	 * the sky in too many places, to be a room.
	 *
	 * <p>The wall between the camera and the room is left out, like the open front of a doll's house, so the whole
	 * floor shows.
	 */
	private static @Nullable Room findRoom(Level level, BlockPos feet, int top, int facing) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		if (!open(level, pos.set(feet)) || !covered(level, pos, feet.getX(), feet.getY(), feet.getZ())) {
			return null;
		}
		int bottom = feet.getY() - ROOM_DROP;
		long start = feet.asLong();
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
			for (Direction direction : Direction.values()) {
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
		return new Room(keep, minX, minY, minZ, maxX, maxY, maxZ);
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

	/** Same area, slightly different room (a block placed, a door opened): only rebuild around what changed. */
	private static void rebuildChanges(Minecraft minecraft, Room old, Room wanted) {
		if (minecraft.level == null) {
			return;
		}
		LongOpenHashSet sections = new LongOpenHashSet();
		changedSections(sections, old.keep, wanted.keep);
		changedSections(sections, wanted.keep, old.keep);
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
			for (Direction direction : Direction.values()) {
				sections.add(SectionPos.asLong(SectionPos.blockToSectionCoord(x + direction.getStepX()),
					SectionPos.blockToSectionCoord(y + direction.getStepY()), SectionPos.blockToSectionCoord(z + direction.getStepZ())));
			}
		}
	}

	private static void markDirty(Minecraft minecraft, int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
		minecraft.levelRenderer.setBlocksDirty(minX << 4, minY << 4, minZ << 4, (maxX << 4) + 15, (maxY << 4) + 15, (maxZ << 4) + 15);
	}
}
