package dev.bhored.zocular.smoke;

import dev.bhored.zocular.Keybinds;
import dev.bhored.zocular.Zoom;
import dev.bhored.zocular.camera.CameraControl;
import dev.bhored.zocular.camera.TerrainCut;
import dev.bhored.zocular.camera.FarView;
import dev.bhored.zocular.config.ZocularConfig;
import dev.bhored.zocular.gui.HudEditorScreen;
import dev.bhored.zocular.gui.SettingsScreen;
import dev.bhored.zocular.hud.Splash;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * 1.21.1 has no Fabric client game test API, so this drives a dev client by itself when started with
 * -Dzocular.smoketest=true: it makes a flat creative world, runs each camera mode, checks the camera and saves
 * screenshots, then writes zocular-smoke.txt in the run folder and quits.
 */
public final class SmokeTest implements ClientModInitializer {
	private record Step(int delay, String name, Consumer<Minecraft> action) {
	}

	private final List<Step> steps = new ArrayList<>();
	private final List<String> results = new ArrayList<>();
	private int failures;
	private boolean worldRequested;
	private int loadedTicks;
	private int index;
	private int waitLeft;
	private boolean finished;
	private Vec3 before = Vec3.ZERO;

	@Override
	public void onInitializeClient() {
		if (!Boolean.getBoolean("zocular.smoketest")) {
			return;
		}
		buildSteps();
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
	}

	private void tick(Minecraft minecraft) {
		if (finished) {
			return;
		}
		if (!worldRequested) {
			// A fresh run folder opens on the accessibility onboarding screen, not the title screen.
			if (minecraft.screen != null && minecraft.level == null && minecraft.getOverlay() == null) {
				minecraft.options.onboardAccessibility = false;
				worldRequested = true;
				createWorld(minecraft);
			}
			return;
		}
		if (minecraft.level == null || minecraft.player == null || minecraft.screen != null && loadedTicks == 0) {
			return;
		}
		if (loadedTicks++ < 60) {
			return;
		}
		if (waitLeft-- > 0) {
			return;
		}
		if (index >= steps.size()) {
			finish(minecraft);
			return;
		}
		Step step = steps.get(index++);
		try {
			step.action().accept(minecraft);
		} catch (Throwable t) {
			fail(step.name() + " threw " + t);
		}
		waitLeft = step.delay();
	}

	private static void createWorld(Minecraft minecraft) {
		GameRules rules = new GameRules();
		rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
		rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
		LevelSettings settings = new LevelSettings("zocular-smoke", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules,
			WorldDataConfiguration.DEFAULT);
		minecraft.createWorldOpenFlows().createFreshLevel("zocular-smoke", settings, new WorldOptions(20261129L, false, false),
			registries -> registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
			new TitleScreen());
	}

	private void buildSteps() {
		step(40, "set up the world", minecraft -> {
			command(minecraft, "time set 6000");
			command(minecraft, "weather clear");
			command(minecraft, "fill ~5 ~ ~5 ~9 ~6 ~9 minecraft:oak_log");
			command(minecraft, "fill ~-8 ~ ~3 ~-4 ~3 ~7 minecraft:stone_bricks");
			command(minecraft, "fill ~-14 ~ ~-10 ~-11 ~4 ~-7 minecraft:oak_planks");
			command(minecraft, "summon minecraft:sheep ~3 ~ ~-4 {NoAI:1b}");
			command(minecraft, "summon minecraft:cow ~-3 ~ ~-6 {NoAI:1b}");
			command(minecraft, "tp @p ~ ~ ~ 45 10");
		});
		shot("world");

		// Zoom: hold the key, it settles at the starting level and the world FOV narrows.
		step(20, "hold zoom", minecraft -> hold(Keybinds.ZOOM, true));
		step(0, "zoom level", minecraft -> {
			float level = Zoom.magnification();
			check(Math.abs(level - ZocularConfig.get().zoom.startLevel) < 0.05F, "zoom settles at the starting level, got " + level);
			float fov = CameraControl.get().renderFov();
			check(fov < minecraft.options.fov().get() * 0.5F, "the FOV hook narrows the view while zoomed, got " + fov);
		});
		shot("zoom");
		step(25, "release zoom", minecraft -> hold(Keybinds.ZOOM, false));
		step(0, "zoom eased out", minecraft -> check(!Zoom.isVisible(), "zoom eases back out after letting go"));

		// Far view: in third person the Zoom key pulls the camera back and the fog moves with it.
		step(15, "third person", minecraft -> {
			minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			minecraft.player.setXRot(40.0F);
		});
		step(3, "press zoom in third person", minecraft -> {
			double normal = cameraDistance(minecraft);
			check(normal < 6.0, "vanilla third person sits close, got " + normal);
			hold(Keybinds.ZOOM, true);
		});
		step(40, "let go of zoom", minecraft -> hold(Keybinds.ZOOM, false));
		step(0, "far view distance", minecraft -> {
			double distance = cameraDistance(minecraft);
			check(FarView.isPulled(), "the far view is on");
			check(distance > 9.0 && distance < 15.0, "the camera sits at the 12-block pull-back, got " + distance);
			check(FarView.extraDistance() > 0.0F, "the fog is pushed out with the camera");
		});
		shot("far-view");
		step(3, "press zoom again", minecraft -> hold(Keybinds.ZOOM, true));
		step(40, "let go", minecraft -> hold(Keybinds.ZOOM, false));
		step(5, "far view off", minecraft -> {
			check(!FarView.isPulled(), "pressing Zoom again brings the camera back");
			check(cameraDistance(minecraft) < 6.0, "the camera is back close, got " + cameraDistance(minecraft));
			minecraft.options.setCameraType(CameraType.FIRST_PERSON);
		});

		// Freecam: the camera leaves the player, a click adds a keyframe, and the panel shows.
		step(15, "freecam on", minecraft -> press(Keybinds.FREECAM));
		step(10, "add a keyframe", minecraft -> {
			check(CameraControl.get().mode() == CameraControl.Mode.FREECAM, "freecam is on");
			KeyMapping.click(KeyBindingHelper.getBoundKeyOf(minecraft.options.keyAttack));
		});
		step(0, "keyframe added", minecraft -> check(CameraControl.get().path().size() == 1,
			"a click adds a keyframe, got " + CameraControl.get().path().size()));
		shot("freecam");
		step(15, "freecam off", minecraft -> press(Keybinds.FREECAM));
		step(0, "freecam gone", minecraft -> {
			check(CameraControl.get().mode() == CameraControl.Mode.NONE, "freecam is off");
			check(!minecraft.options.hideGui, "the HUD is back");
		});

		// Cinematic: the camera leaves the player, the HUD hides and the letterbox shows.
		step(80, "cinematic on", minecraft -> press(Keybinds.CINEMATIC));
		step(0, "cinematic running", minecraft -> {
			check(CameraControl.get().mode() == CameraControl.Mode.CINEMATIC, "the cinematic camera is on");
			check(minecraft.options.hideGui, "the cinematic camera hides the HUD");
			check(cameraDistance(minecraft) > 1.0, "the cinematic camera leaves the player, got " + cameraDistance(minecraft));
		});
		shot("cinematic");
		step(100, "cinematic off", minecraft -> press(Keybinds.CINEMATIC));
		step(0, "cinematic gone", minecraft -> {
			check(CameraControl.get().mode() == CameraControl.Mode.NONE, "the cinematic camera is off");
			check(!minecraft.options.hideGui, "the HUD is back after the cinematic camera");
		});

		// Overhead and League: the title shows, the cursor comes free, and both switch off again.
		step(6, "overhead on", minecraft -> press(Keybinds.OVERHEAD));
		step(0, "overhead splash", minecraft -> {
			check(CameraControl.get().mode() == CameraControl.Mode.OVERHEAD, "the overhead view is on");
			check(Splash.isShowing(), "the Zocular title shows");
		});
		shot("overhead-splash");
		step(70, "overhead settles", minecraft -> {
		});
		step(0, "overhead cursor", minecraft -> {
			check(!minecraft.mouseHandler.isMouseGrabbed(), "the cursor is free in the overhead view");
			check(cameraDistance(minecraft) > 5.0, "the overhead camera is above the player, got " + cameraDistance(minecraft));
		});
		shot("overhead");
		step(20, "overhead off", minecraft -> press(Keybinds.OVERHEAD));
		step(0, "overhead gone", minecraft -> check(CameraControl.get().mode() == CameraControl.Mode.NONE, "the overhead view is off"));
		step(70, "league on", minecraft -> press(Keybinds.LEAGUE));
		step(0, "league running", minecraft -> check(CameraControl.get().leagueActive(), "League mode is on"));
		shot("league");
		step(20, "league off", minecraft -> press(Keybinds.LEAGUE));
		step(0, "league gone", minecraft -> check(CameraControl.get().mode() == CameraControl.Mode.NONE, "League mode is off"));

		// RPG view: the camera stays north-up behind and above, a roof doesn't pull it in, and the movement keys
		// walk across the screen with the player facing the way they walk.
		step(10, "face west", minecraft -> minecraft.player.setYRot(90.0F));
		step(60, "rpg on", minecraft -> press(Keybinds.RPG));
		step(0, "rpg camera", minecraft -> {
			check(CameraControl.get().rpgActive(), "the RPG view is on");
			check(!CameraControl.get().keepsCursor(), "the RPG view leaves the mouse to aim, no free cursor");
			Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
			Vec3 eye = minecraft.player.getEyePosition();
			check(camera.z > eye.z + 5.0, "the RPG camera sits south of the player looking north, camera z " + camera.z + " eye z " + eye.z);
			check(Math.abs(camera.x - eye.x) < 0.5, "north is straight up the screen, camera x " + camera.x + " eye x " + eye.x);
			double distance = camera.distanceTo(eye);
			check(distance > 12.0 && distance < 18.0, "the RPG camera sits about 16 blocks away, got " + distance);
		});
		shot("rpg");
		step(10, "roof", minecraft -> command(minecraft, "fill ~-3 ~3 ~-3 ~3 ~3 ~3 minecraft:oak_planks"));
		step(0, "roof check", minecraft -> check(cameraDistance(minecraft) > 12.0,
			"a roof over the player must not pull the RPG camera in, got " + cameraDistance(minecraft)));
		step(0, "roof cut", minecraft -> {
			double cut = CameraControl.get().rpgCut();
			double expected = Math.floor(minecraft.player.getY()) + 3 - 0.02;
			check(Math.abs(cut - expected) < 0.01, "the roof is cut away just under it, cut at " + cut + ", expected " + expected);
			int y = (int) Math.floor(minecraft.player.getY());
			int x = minecraft.player.getBlockX();
			int z = minecraft.player.getBlockZ();
			check(TerrainCut.hides(x, y + 3, z) && !TerrainCut.hides(x, y + 2, z), "the roof is hidden from the chunks, the room under it kept");
		});
		shot("rpg-cutaway");

		// Walls under the roof make a closed room: only the room is drawn, without the wall nearest the camera.
		step(5, "walls", minecraft -> {
			for (String wall : new String[] {"fill ~-3 ~ ~-3 ~3 ~2 ~-3", "fill ~-3 ~ ~3 ~3 ~2 ~3", "fill ~-3 ~ ~-3 ~-3 ~2 ~3", "fill ~3 ~ ~-3 ~3 ~2 ~3"}) {
				command(minecraft, wall + " minecraft:stone");
			}
		});
		step(30, "room", minecraft -> {
			int y = (int) Math.floor(minecraft.player.getY());
			int x = minecraft.player.getBlockX();
			int z = minecraft.player.getBlockZ();
			check(TerrainCut.roomShown(), "a closed room switches to the room view");
			check(!TerrainCut.hides(x, y - 1, z) && !TerrainCut.hides(x, y + 1, z - 3), "the room's floor and back wall stay");
			check(TerrainCut.hides(x + 8, y - 1, z), "the ground outside the room is hidden");
			check(TerrainCut.hides(x, y + 1, z + 3), "the wall between the camera and the room is hidden");
		});
		shot("rpg-room");
		// Chests, beds and modded furniture are drawn apart from the chunk: the one in the room gets the room's
		// lights, the one on the cut-away roof is hidden with it.
		step(5, "chests", minecraft -> {
			command(minecraft, "setblock ~-2 ~ ~1 minecraft:chest");
			command(minecraft, "setblock ~ ~4 ~ minecraft:chest");
		});
		step(30, "chest light", minecraft -> {
			BlockPos feet = minecraft.player.blockPosition();
			Drawn room = draw(minecraft, feet.offset(-2, 0, 1));
			Drawn roof = draw(minecraft, feet.above(4));
			check(TerrainCut.roomShown(), "the room view stays on with a chest on the roof");
			check(room.found && roof.found, "both test chests are there");
			check(room.vertices > 0, "the chest in the room is drawn");
			check(((room.light >> 4) & 15) >= 13 && ((room.light >> 20) & 15) == 15,
				"the chest in the room gets the room's lights, light " + Integer.toHexString(room.light));
			check(roof.vertices == 0, "the chest on the cut-away roof is hidden with it, drew " + roof.vertices + " vertices");
		});
		step(5, "chests off", minecraft -> {
			command(minecraft, "setblock ~-2 ~ ~1 minecraft:air");
			command(minecraft, "setblock ~ ~4 ~ minecraft:air");
		});
		step(5, "walls off", minecraft -> {
			for (String wall : new String[] {"fill ~-3 ~ ~-3 ~3 ~2 ~-3", "fill ~-3 ~ ~3 ~3 ~2 ~3", "fill ~-3 ~ ~-3 ~-3 ~2 ~3", "fill ~3 ~ ~-3 ~3 ~2 ~3"}) {
				command(minecraft, wall + " minecraft:air");
			}
		});
		step(30, "room gone", minecraft -> check(!TerrainCut.roomShown() && TerrainCut.active(), "with the walls gone only the roof is cut"));
		step(15, "roof off", minecraft -> command(minecraft, "fill ~-3 ~3 ~-3 ~3 ~3 ~3 minecraft:air"));
		step(0, "cut gone", minecraft -> {
			check(Double.isNaN(CameraControl.get().rpgCut()), "the cut goes once the roof is gone");
			check(!TerrainCut.active(), "the chunks are rebuilt whole once the roof is gone");
		});
		step(15, "walk right", minecraft -> {
			before = minecraft.player.position();
			minecraft.options.keyRight.setDown(true);
		});
		step(0, "walked right", minecraft -> {
			minecraft.options.keyRight.setDown(false);
			Vec3 moved = minecraft.player.position().subtract(before);
			check(moved.x > 1.0 && Math.abs(moved.z) < 0.3, "D walks right on the screen (east), moved " + moved);
			float yaw = minecraft.player.getYRot();
			check(Math.abs(Mth.wrapDegrees(yaw + 90.0F)) < 10.0F, "walking right faces east, yaw " + yaw);
		});
		shot("rpg-walked-right");
		step(15, "walk up", minecraft -> {
			before = minecraft.player.position();
			minecraft.options.keyUp.setDown(true);
		});
		step(0, "walked up", minecraft -> {
			minecraft.options.keyUp.setDown(false);
			Vec3 moved = minecraft.player.position().subtract(before);
			check(moved.z < -1.0 && Math.abs(moved.x) < 0.3, "W walks up the screen (north), moved " + moved);
			float yaw = minecraft.player.getYRot();
			check(Math.abs(Mth.wrapDegrees(yaw - 180.0F)) < 10.0F, "walking up faces north, yaw " + yaw);
		});
		step(40, "turn", minecraft -> press(Keybinds.ROLL_RIGHT));
		step(0, "turned", minecraft -> {
			float yaw = CameraControl.get().overhead().yaw();
			check(Math.abs(Mth.wrapDegrees(yaw - 270.0F)) < 3.0F, "] turns the RPG camera a quarter, yaw " + yaw);
		});
		step(40, "turn back", minecraft -> press(Keybinds.ROLL_LEFT));
		step(5, "rpg off", minecraft -> press(Keybinds.RPG));
		step(0, "rpg gone", minecraft -> check(CameraControl.get().mode() == CameraControl.Mode.NONE, "the RPG view is off"));

		// The two Zocular screens.
		step(15, "settings", minecraft -> minecraft.setScreen(new SettingsScreen(null)));
		shot("settings");
		step(15, "hud editor", minecraft -> minecraft.setScreen(new HudEditorScreen(null)));
		shot("hud-editor");
		step(5, "close", minecraft -> minecraft.setScreen(null));
	}

	private void step(int wait, String name, Consumer<Minecraft> action) {
		steps.add(new Step(wait, name, action));
	}

	private void shot(String name) {
		step(2, "screenshot " + name, minecraft -> Screenshot.grab(minecraft.gameDirectory, "smoke-" + name + ".png",
			minecraft.getMainRenderTarget(), message -> {
			}));
	}

	private static void command(Minecraft minecraft, String command) {
		minecraft.player.connection.sendCommand(command);
	}

	private static void press(KeyMapping mapping) {
		KeyMapping.click(KeyBindingHelper.getBoundKeyOf(mapping));
	}

	// Sets our binding directly: in 1.21.1 a key shared with a vanilla binding (Zoom's C) may only reach that one.
	private static void hold(KeyMapping mapping, boolean down) {
		mapping.setDown(down);
	}

	/** Draws the block entity at this spot into a recorder: how many vertices it drew, and with what light. */
	private static Drawn draw(Minecraft minecraft, BlockPos pos) {
		Drawn drawn = new Drawn();
		BlockEntity blockEntity = minecraft.level.getBlockEntity(pos);
		drawn.found = blockEntity != null;
		if (blockEntity != null) {
			minecraft.getBlockEntityRenderDispatcher().render(blockEntity, 1.0F, new PoseStack(), drawn);
		}
		return drawn;
	}

	private static final class Drawn implements MultiBufferSource, VertexConsumer {
		boolean found;
		int vertices;
		int light = -1;

		@Override
		public VertexConsumer getBuffer(RenderType type) {
			return this;
		}

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			vertices++;
			return this;
		}

		@Override
		public VertexConsumer setColor(int red, int green, int blue, int alpha) {
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			light = u | v << 16;
			return this;
		}

		@Override
		public VertexConsumer setNormal(float x, float y, float z) {
			return this;
		}
	}

	private static double cameraDistance(Minecraft minecraft) {
		Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
		return camera.distanceTo(minecraft.player.getEyePosition());
	}

	private void check(boolean ok, String what) {
		results.add((ok ? "PASS " : "FAIL ") + what);
		if (!ok) {
			failures++;
		}
	}

	private void fail(String what) {
		results.add("FAIL " + what);
		failures++;
	}

	private void finish(Minecraft minecraft) {
		finished = true;
		results.add(failures == 0 ? "ALL PASSED" : failures + " FAILED");
		try {
			Files.write(minecraft.gameDirectory.toPath().resolve("zocular-smoke.txt"), results);
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
		results.forEach(line -> System.out.println("[zocular-smoke] " + line));
		minecraft.stop();
	}
}
