package dev.bhored.zocular.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.bhored.zocular.Keybinds;
import dev.bhored.zocular.Zoom;
import dev.bhored.zocular.camera.CameraControl;
import dev.bhored.zocular.camera.TargetOutline;
import dev.bhored.zocular.camera.TerrainCut;
import dev.bhored.zocular.camera.FarView;
import dev.bhored.zocular.config.Settings;
import dev.bhored.zocular.config.ZocularConfig;
import dev.bhored.zocular.gui.HudEditorScreen;
import dev.bhored.zocular.gui.SettingsScreen;
import dev.bhored.zocular.hud.Splash;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Drives the real client: clicks through every settings page, then checks zoom, freecam, camera paths and the
 * cinematic camera in a flat test world. Screenshots land in build/run/clientGameTest/screenshots.
 */
public final class ZocularClientTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		if (Boolean.getBoolean("zocular.showcase")) {
			return;
		}
		TestInput input = context.getInput();
		input.resizeWindow(1920, 1080);
		context.waitTicks(2);
		checkDefaultKeys(context);
		// A run that stopped early can leave the RPG view remembered, and it would switch itself on in the new world.
		context.runOnClient(minecraft -> ZocularConfig.get().rpg.resume = false);

		settingsPages(context, "title");
		compactLayout(context, input);

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			world.getConnection().waitForChunksRender();
			world.getServer().runCommand("time set 6000");
			world.getServer().runCommand("weather clear");
			world.getServer().runCommand("fill ~5 ~ ~5 ~9 ~6 ~9 minecraft:oak_log");
			world.getServer().runCommand("fill ~-8 ~ ~3 ~-4 ~3 ~7 minecraft:stone_bricks");
			world.getServer().runCommand("fill ~-14 ~ ~-10 ~-11 ~4 ~-7 minecraft:oak_planks");
			world.getServer().runCommand("fill ~8 ~-1 ~-12 ~12 ~-1 ~-8 minecraft:water");
			world.getServer().runCommand("summon minecraft:sheep ~3 ~ ~-4 {NoAI:1b}");
			world.getServer().runCommand("summon minecraft:cow ~-3 ~ ~-6 {NoAI:1b}");
			world.getServer().runCommand("tp @p ~ ~ ~ 45 10");
			context.waitTicks(20);
			world.getConnection().waitForChunksRender();
			context.takeScreenshot("world");

			zoom(context, input);
			farView(context, input);
			freecamAndPath(context, input);
			cinematic(context, input);
			shoulder(context, input);
			overhead(context, input, world);
			rpg(context, input, world);
			rpgCave(context, input, world);
			league(context, input, world);
			hudEditor(context, input);
			settingsPages(context, "ingame");
		}
	}

	private static void settingsPages(ClientGameTestContext context, String prefix) {
		context.setScreen(() -> new SettingsScreen(null));
		context.waitTicks(8);
		for (int page = 0; page < Settings.PAGES.size(); page++) {
			clickSidebar(context, page);
			context.waitTicks(6);
			context.takeScreenshot(prefix + "-settings-" + Settings.PAGES.get(page).id());
		}
		clickSidebar(context, 0);
		context.waitTicks(4);
		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(2);
	}

	private static void compactLayout(ClientGameTestContext context, TestInput input) {
		input.resizeWindow(1024, 768);
		context.setScreen(() -> new SettingsScreen(null));
		context.waitTicks(6);
		clickSidebar(context, 1);
		context.waitTicks(6);
		context.takeScreenshot("compact-settings");
		input.pressKey(InputConstants.KEY_ESCAPE);
		input.resizeWindow(1920, 1080);
		context.waitTicks(2);
	}

	private static void clickSidebar(ClientGameTestContext context, int page) {
		double[] point = context.computeOnClient(minecraft -> {
			int width = minecraft.getWindow().getGuiScaledWidth();
			int height = minecraft.getWindow().getGuiScaledHeight();
			int panelWidth = Math.min(width - 16, 470);
			int panelHeight = Math.min(height - 16, 300);
			int panelX = (width - panelWidth) / 2;
			int panelY = (height - panelHeight) / 2;
			boolean compact = panelWidth < 380;
			double guiX = panelX + 20;
			double guiY = panelY + (compact ? 36 : 46) + page * 22 + 10;
			double scale = minecraft.getWindow().getScreenWidth() / (double) width;
			return new double[] {guiX * scale, guiY * scale};
		});
		context.getInput().setCursorPos(point[0], point[1]);
		context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
	}

	private static void zoom(ClientGameTestContext context, TestInput input) {
		input.holdKey(Keybinds.ZOOM);
		context.waitTicks(15);
		float level = context.computeOnClient(minecraft -> Zoom.magnification());
		check(Math.abs(level - ZocularConfig.get().zoom.startLevel) < 0.05F, "zoom should settle at the starting level, got " + level);
		context.takeScreenshot("zoom");

		input.scroll(3.0);
		context.waitTicks(15);
		float scrolled = context.computeOnClient(minecraft -> Zoom.magnification());
		check(scrolled > level * 1.5F, "scrolling should zoom in further, got " + scrolled);
		context.takeScreenshot("zoom-scrolled");

		input.releaseKey(Keybinds.ZOOM);
		context.waitTicks(20);
		check(!context.computeOnClient(minecraft -> Zoom.isVisible()), "zoom should ease back out after releasing the key");
	}

	/** In third person the Zoom key swings the camera far back, and scrolling takes it further out. */
	private static void farView(ClientGameTestContext context, TestInput input) {
		int renderDistance = context.computeOnClient(minecraft -> minecraft.options.renderDistance().get());
		context.runOnClient(minecraft -> {
			minecraft.options.renderDistance().set(12);
			minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			minecraft.player.setXRot(40.0F);
		});
		context.waitTicks(5);
		double normal = cameraGap(context);
		check(normal < 6.0, "vanilla third person should sit close, got " + normal);

		// Hold Zoom the way a player does. A held key sends repeat signals that Minecraft counts as clicks; the
		// far view must switch on once and stay on, not flick on and off with every repeat.
		input.holdKey(Keybinds.ZOOM);
		context.waitTicks(3);
		for (int i = 0; i < 12; i++) {
			context.runOnClient(minecraft -> KeyMapping.click(KeyMappingHelper.getBoundKeyOf(Keybinds.ZOOM)));
			context.waitTicks(1);
			check(FarView.isPulled(), "holding Zoom must keep the far view on (repeat " + i + ")");
		}
		input.releaseKey(Keybinds.ZOOM);
		context.waitTicks(30);
		check(FarView.isPulled(), "the far view should stay locked after letting go of Zoom");
		check(!Zoom.isEngaged(), "the normal zoom must not engage in third person");
		double pulled = cameraGap(context);
		check(pulled > 9.0 && pulled < 15.0, "the camera should sit at the 12-block pull-back distance, got " + pulled);
		context.takeScreenshot("far-view");

		input.scroll(-15.0);
		context.runOnClient(minecraft -> minecraft.player.setXRot(65.0F));
		context.waitTicks(40);
		double far = cameraGap(context);
		check(far > 60.0, "scrolling should take the camera much further out, got " + far);
		check(FarView.extraDistance() > 50.0F, "the fog should be pushed out with the camera");
		context.takeScreenshot("far-view-max");

		input.pressKey(Keybinds.ZOOM);
		context.waitTicks(30);
		check(!FarView.isPulled(), "pressing Zoom again should bring the camera back");
		double back = cameraGap(context);
		check(back < 6.0, "the camera should be back at the normal distance, got " + back);

		context.runOnClient(minecraft -> {
			minecraft.options.renderDistance().set(renderDistance);
			minecraft.options.setCameraType(CameraType.FIRST_PERSON);
			minecraft.player.setXRot(10.0F);
		});
		context.waitTicks(3);
	}

	private static double cameraGap(ClientGameTestContext context) {
		return context.computeOnClient(minecraft ->
			minecraft.gameRenderer.mainCamera().position().distanceTo(minecraft.player.getEyePosition()));
	}

	private static void freecamAndPath(ClientGameTestContext context, TestInput input) {
		Vec3 playerBefore = context.computeOnClient(minecraft -> minecraft.player.position());
		input.pressKey(Keybinds.FREECAM);
		context.waitTicks(2);
		check(CameraControl.get().mode() == CameraControl.Mode.FREECAM, "freecam should be active");

		input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		input.holdKeyFor(options -> options.keyDown, 12);
		input.holdKeyFor(options -> options.keyJump, 8);
		input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		input.holdKeyFor(options -> options.keyLeft, 14);
		input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(5);
		context.takeScreenshot("freecam");

		input.pressKey(Keybinds.FREECAM_PANEL);
		context.waitTicks(2);
		check(ZocularConfig.get().hud.freecamPanel == ZocularConfig.PanelMode.COMPACT, "the panel key should collapse the freecam panel");
		context.takeScreenshot("freecam-compact");
		input.pressKey(Keybinds.FREECAM_PANEL);
		context.waitTicks(2);
		check(ZocularConfig.get().hud.freecamPanel == ZocularConfig.PanelMode.HIDDEN, "a second press should hide the freecam panel");
		context.takeScreenshot("freecam-hidden");
		input.pressKey(Keybinds.FREECAM_PANEL);
		context.waitTicks(2);
		check(ZocularConfig.get().hud.freecamPanel == ZocularConfig.PanelMode.FULL, "a third press should bring the full panel back");

		Vec3 playerAfter = context.computeOnClient(minecraft -> minecraft.player.position());
		check(playerAfter.distanceTo(playerBefore) < 0.01, "the player must stay put while freecam moves");
		check(CameraControl.get().path().size() == 3, "three keyframes should be recorded");
		Vec3 camera = context.computeOnClient(minecraft -> minecraft.gameRenderer.mainCamera().position());
		check(camera.distanceTo(playerBefore) > 2.0, "the camera should have flown away from the player");

		input.pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		context.waitTicks(40);
		check(CameraControl.get().path().isPlaying(), "the path should be playing");
		context.takeScreenshot("path-playing");

		input.pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		input.pressKey(Keybinds.FREECAM);
		context.waitTicks(3);
		check(CameraControl.get().mode() == CameraControl.Mode.NONE, "freecam should be off");
		check(context.computeOnClient(minecraft -> minecraft.options.getCameraType()) == CameraType.FIRST_PERSON, "first person should be restored");
		check(!context.computeOnClient(minecraft -> minecraft.gui.hud.isHidden()), "the HUD should be visible again");

		pathPlayAlong(context, input);
	}

	/** With Play while it runs on, the player walks during the shot and gets the camera back when it ends. */
	private static void pathPlayAlong(ClientGameTestContext context, TestInput input) {
		ZocularConfig.CameraPath config = ZocularConfig.get().path;
		boolean previousPlayAlong = config.playAlong;
		float previousDuration = config.duration;
		config.playAlong = true;
		config.duration = 3.0F;
		try {
			input.pressKey(Keybinds.FREECAM);
			context.waitTicks(2);
			input.holdKeyFor(options -> options.keyJump, 10);
			input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
			input.holdKeyFor(options -> options.keyRight, 10);
			check(CameraControl.get().path().size() >= 2, "the path should have keyframes to play");

			Vec3 before = context.computeOnClient(minecraft -> minecraft.player.position());
			input.pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
			context.waitTicks(2);
			check(CameraControl.get().playingAlong(), "the player should have control while the path plays");
			check(!CameraControl.get().capturesLook(), "the mouse should turn the player again");

			input.holdKeyFor(options -> options.keyUp, 20);
			Vec3 after = context.computeOnClient(minecraft -> minecraft.player.position());
			check(after.distanceTo(before) > 1.0, "the player should walk during the shot, moved " + after.distanceTo(before));
			check(CameraControl.get().mode() == CameraControl.Mode.FREECAM, "the shot should still be running");
			double gap = context.computeOnClient(minecraft ->
				minecraft.gameRenderer.mainCamera().position().distanceTo(minecraft.player.getEyePosition()));
			check(gap > 0.5, "the camera should stay on the path, not on the player, gap " + gap);
			context.takeScreenshot("path-play-along");

			context.waitTicks(50);
			check(CameraControl.get().mode() == CameraControl.Mode.NONE, "the camera should come back to the player when the shot ends");
			check(context.computeOnClient(minecraft -> minecraft.options.getCameraType()) == CameraType.FIRST_PERSON, "first person should be restored");
			check(!context.computeOnClient(minecraft -> minecraft.gui.hud.isHidden()), "the HUD should be visible again");
		} finally {
			config.playAlong = previousPlayAlong;
			config.duration = previousDuration;
		}
	}

	/**
	 * The overhead view: put the cursor over a block on screen, click to mine it, click again to build there,
	 * and check that W walks up the screen.
	 */
	private static void overhead(ClientGameTestContext context, TestInput input, TestSingleplayerContext world) {
		world.getServer().runCommand("gamemode creative @a");
		world.getServer().runCommand("tp @p 0.5 -60 20.5 0 10");
		world.getServer().runCommand("setblock 2 -60 20 minecraft:gold_block");
		world.getServer().runCommand("clear @p");
		world.getServer().runCommand("give @p minecraft:oak_planks 16");
		input.pressKey(options -> options.keyHotbarSlots[0]);
		context.waitTicks(10);
		BlockPos gold = new BlockPos(2, -60, 20);

		input.pressKey(Keybinds.OVERHEAD);
		context.waitTicks(16);
		check(CameraControl.get().mode() == CameraControl.Mode.OVERHEAD, "the overhead view should be on");
		check(Splash.isShowing(), "the Zocular title should show when the overhead view switches on");
		context.takeScreenshot("overhead-splash");
		context.waitTicks(40);
		check(!Splash.isShowing(), "the title should be gone after a couple of seconds");
		check(!context.computeOnClient(minecraft -> minecraft.mouseHandler.isMouseGrabbed()), "the cursor should be free");

		double[] onGold = project(context, Vec3.atCenterOf(gold).add(0.0, 0.5, 0.0));
		input.setCursorPos(onGold[0], onGold[1]);
		context.waitTicks(3);
		BlockPos aimed = context.computeOnClient(minecraft ->
			minecraft.hitResult instanceof BlockHitResult hit ? hit.getBlockPos() : null);
		check(gold.equals(aimed), "the cursor should point the player at the gold block, got " + aimed);
		context.takeScreenshot("overhead");

		input.pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(5);
		check(context.computeOnClient(minecraft -> minecraft.level.getBlockState(gold).isAir()), "clicking should mine the block under the cursor");
		check(!context.computeOnClient(minecraft -> minecraft.mouseHandler.isMouseGrabbed()), "clicking must not grab the mouse");

		double[] onGround = project(context, Vec3.atCenterOf(gold).subtract(0.0, 0.5, 0.0));
		input.setCursorPos(onGround[0], onGround[1]);
		context.waitTicks(3);
		input.pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		context.waitTicks(5);
		check(context.computeOnClient(minecraft -> minecraft.level.getBlockState(gold).is(Blocks.OAK_PLANKS)), "right-clicking should place a block where the cursor is");
		context.takeScreenshot("overhead-built");

		input.pressKey(Keybinds.ROLL_RIGHT);
		context.waitTicks(20);
		Vec3 before = context.computeOnClient(minecraft -> minecraft.player.position());
		float cameraYaw = CameraControl.get().overhead().yaw();
		input.holdKeyFor(options -> options.keyUp, 20);
		Vec3 moved = context.computeOnClient(minecraft -> minecraft.player.position()).subtract(before).multiply(1.0, 0.0, 1.0);
		Vec3 up = Vec3.directionFromRotation(0.0F, cameraYaw);
		check(moved.length() > 1.0, "W should walk, moved " + moved.length());
		check(moved.normalize().dot(up) > 0.85, "W should walk up the screen, dot " + moved.normalize().dot(up));
		context.takeScreenshot("overhead-walked");

		input.pressKey(Keybinds.OVERHEAD);
		context.waitTicks(3);
		check(CameraControl.get().mode() == CameraControl.Mode.NONE, "the overhead view should be off");
		check(context.computeOnClient(minecraft -> minecraft.options.getCameraType()) == CameraType.FIRST_PERSON, "first person should be restored");
		world.getServer().runCommand("clear @p");
	}

	/**
	 * The RPG view: the camera stays north-up behind and above the player, a roof doesn't pull it in, the movement
	 * keys walk across the screen and the player turns to face the way they walk.
	 */
	private static void rpg(ClientGameTestContext context, TestInput input, TestSingleplayerContext world) {
		world.getServer().runCommand("tp @p 0.5 -60 20.5 90 0");
		context.waitTicks(10);

		input.pressKey(Keybinds.RPG);
		context.waitTicks(16);
		check(CameraControl.get().rpgActive(), "the RPG view should be on");
		check(Splash.isShowing(), "the Zocular title should show when the RPG view switches on");
		check(context.computeOnClient(minecraft -> minecraft.mouseHandler.isMouseGrabbed()), "the RPG view should keep the mouse captured");
		context.waitTicks(40);

		Vec3 eye = context.computeOnClient(minecraft -> minecraft.player.getEyePosition());
		Vec3 camera = context.computeOnClient(minecraft -> minecraft.gameRenderer.mainCamera().position());
		check(camera.z > eye.z + 5.0, "the camera should sit south of the player and look north, camera z " + camera.z + " eye z " + eye.z);
		check(Math.abs(camera.x - eye.x) < 0.5, "north should be straight up the screen, camera x " + camera.x + " eye x " + eye.x);
		double distance = camera.distanceTo(eye);
		check(distance > 12.0 && distance < 18.0, "the RPG camera should sit about 16 blocks away, got " + distance);
		context.takeScreenshot("rpg");

		world.getServer().runCommand("fill -3 -57 17 3 -57 23 minecraft:oak_planks");
		context.waitTicks(10);
		double roofed = context.computeOnClient(minecraft -> minecraft.gameRenderer.mainCamera().position().distanceTo(minecraft.player.getEyePosition()));
		check(roofed > 12.0, "a roof over the player must not pull the RPG camera in, got " + roofed);
		double cut = CameraControl.get().rpgCut();
		check(Math.abs(cut - (-57.02)) < 0.01, "the roof should be cut away just under it, cut at " + cut);
		check(TerrainCut.hides(0, -57, 20) && !TerrainCut.hides(0, -58, 20), "the roof should be hidden from the chunks, the room under it kept");
		context.takeScreenshot("rpg-cutaway");

		// Walls under the roof make a closed room: only the room is drawn, without the wall nearest the camera.
		for (String wall : new String[] {"fill -3 -60 17 3 -58 17", "fill -3 -60 23 3 -58 23", "fill -3 -60 17 -3 -58 23", "fill 3 -60 17 3 -58 23"}) {
			world.getServer().runCommand(wall + " minecraft:stone");
		}
		context.waitTicks(30);
		check(TerrainCut.roomShown(), "a closed room should switch to the room view");
		check(!TerrainCut.hides(0, -61, 20) && !TerrainCut.hides(0, -59, 17), "the room's floor and back wall should stay");
		check(TerrainCut.hides(8, -61, 20), "the ground outside the room should be hidden");
		check(TerrainCut.hides(0, -59, 23), "the wall between the camera and the room should be hidden");
		context.takeScreenshot("rpg-room");
		roomBlockEntities(context, world);
		roomDoorway(context, world);
		entityCulling(context, world);
		for (String wall : new String[] {"fill -3 -60 17 3 -58 17", "fill -3 -60 23 3 -58 23", "fill -3 -60 17 -3 -58 23", "fill 3 -60 17 3 -58 23"}) {
			world.getServer().runCommand(wall + " minecraft:air");
		}
		context.waitTicks(30);
		check(!TerrainCut.roomShown() && TerrainCut.active(), "with the walls gone only the roof should be cut");
		world.getServer().runCommand("fill -3 -57 17 3 -57 23 minecraft:air");
		context.waitTicks(15);
		check(Double.isNaN(CameraControl.get().rpgCut()), "the cut should go once the roof is gone");
		check(!TerrainCut.active(), "the chunks should be rebuilt whole once the roof is gone");

		Vec3 before = context.computeOnClient(minecraft -> minecraft.player.position());
		input.holdKeyFor(options -> options.keyRight, 15);
		Vec3 right = context.computeOnClient(minecraft -> minecraft.player.position()).subtract(before);
		float facingRight = context.computeOnClient(minecraft -> minecraft.player.getYRot());
		check(right.x > 1.0 && Math.abs(right.z) < 0.3, "D should walk right on the screen (east), moved " + right);
		check(Math.abs(Mth.wrapDegrees(facingRight + 90.0F)) < 10.0F, "walking right should face east, yaw " + facingRight);
		context.takeScreenshot("rpg-walked-right");

		before = context.computeOnClient(minecraft -> minecraft.player.position());
		input.holdKeyFor(options -> options.keyUp, 15);
		Vec3 up = context.computeOnClient(minecraft -> minecraft.player.position()).subtract(before);
		float facingUp = context.computeOnClient(minecraft -> minecraft.player.getYRot());
		check(up.z < -1.0 && Math.abs(up.x) < 0.3, "W should walk up the screen (north), moved " + up);
		check(Math.abs(Mth.wrapDegrees(facingUp - 180.0F)) < 10.0F, "walking up should face north, yaw " + facingUp);

		input.pressKey(Keybinds.ROLL_RIGHT);
		context.waitTicks(40);
		float turned = CameraControl.get().overhead().yaw();
		check(Math.abs(Mth.wrapDegrees(turned - 270.0F)) < 3.0F, "] should turn the RPG camera a quarter, yaw " + turned);
		input.pressKey(Keybinds.ROLL_LEFT);
		context.waitTicks(40);
		targetOutline(context, world);

		// Leaving the world (or quitting, or dying) ends the view but the game remembers it was on.
		check(ZocularConfig.get().rpg.resume, "turning the RPG view on should be remembered");
		context.runOnClient(minecraft -> CameraControl.get().onDisconnect(minecraft));
		check(!CameraControl.get().rpgActive(), "leaving the world should end the RPG view");
		context.waitTicks(5);
		check(CameraControl.get().rpgActive(), "the RPG view should come back on by itself when the player is back");
		context.waitTicks(40);

		input.pressKey(Keybinds.RPG);
		context.waitTicks(3);
		check(CameraControl.get().mode() == CameraControl.Mode.NONE, "the RPG view should be off");
		check(!ZocularConfig.get().rpg.resume, "turning the RPG view off should be remembered too");
		context.runOnClient(minecraft -> CameraControl.get().onDisconnect(minecraft));
		context.waitTicks(5);
		check(CameraControl.get().mode() == CameraControl.Mode.NONE, "a view the player turned off should stay off");
		check(context.computeOnClient(minecraft -> minecraft.options.getCameraType()) == CameraType.FIRST_PERSON, "first person should be restored");
	}

	/**
	 * The RPG view has no crosshair, so the mob the player is aiming at gets a white outline: only while it is in
	 * reach, never while it is invisible, and not with the setting off.
	 */
	private static void targetOutline(ClientGameTestContext context, TestSingleplayerContext world) {
		world.getServer().runCommand("tp @p 0.5 -60 20.5 180 30");
		world.getServer().runCommand("summon minecraft:pig 0.5 -60 18.5 {NoAI:1b,Tags:[\"zocular_target\"]}");
		ZocularConfig.Rpg config = ZocularConfig.get().rpg;
		try {
			context.waitTicks(10);
			check(context.computeOnClient(minecraft -> minecraft.crosshairPickEntity instanceof Pig), "the player should be aiming at the test pig");
			int aimed = outlineColor(context);
			check(aimed == TargetOutline.WHITE, "the pig being aimed at should get a white outline, got " + Integer.toHexString(aimed));
			context.takeScreenshot("rpg-target-outline");

			config.outline = false;
			check(outlineColor(context) == 0, "with Outline your target off the pig should have no outline");
			config.outline = true;

			world.getServer().runCommand("effect give @e[tag=zocular_target] minecraft:invisibility 30 0 true");
			context.waitTicks(5);
			check(outlineColor(context) == 0, "an invisible mob must not be outlined");
			world.getServer().runCommand("effect clear @e[tag=zocular_target]");

			world.getServer().runCommand("tp @e[tag=zocular_target] 0.5 -60 12.5");
			context.waitTicks(5);
			check(outlineColor(context) == 0, "a mob out of reach should not be outlined");
		} finally {
			config.outline = true;
			world.getServer().runCommand("kill @e[tag=zocular_target]");
			context.waitTicks(2);
		}
	}

	/** The outline colour the test pig gets in its render state this frame (0 for none). */
	private static int outlineColor(ClientGameTestContext context) {
		return context.computeOnClient(minecraft -> {
			for (Entity entity : minecraft.level.entitiesForRendering()) {
				if (entity instanceof Pig) {
					return minecraft.getEntityRenderDispatcher().getRenderer(entity).createRenderState(entity, 1.0F).outlineColor;
				}
			}
			throw new AssertionError("the test pig should be there");
		});
	}

	/**
	 * Underground the RPG view's cut goes through rock. A block of deepslate with a cave carved in it, too big to count
	 * as a room: a cavern with a raised corner, a step, two pillars and a lower bit of ceiling, and two long tunnels.
	 * Next to it a second cave that doesn't join it, and ores in the rock around, some right where the cut goes.
	 */
	private static void rpgCave(ClientGameTestContext context, TestInput input, TestSingleplayerContext world) {
		world.getServer().runCommand("gamemode creative @a");
		world.getServer().runCommand("tp @p 80.5 -20 2.5 180 0");
		context.waitTicks(20);
		world.getConnection().waitForChunksRender();
		for (int y = -61; y <= -30; y += 3) {
			world.getServer().runCommand("fill 32 " + y + " -48 128 " + Math.min(y + 2, -30) + " 48 minecraft:deepslate");
		}
		for (String cave : new String[] {"70 -60 -8 90 -55 8", "79 -60 -45 81 -58 -9", "91 -60 1 125 -59 2", "93 -58 -14 98 -54 -9",
				"86 -58 10 89 -54 12"}) {
			world.getServer().runCommand("fill " + cave + " minecraft:air");
		}
		for (String rock : new String[] {"70 -60 -8 74 -59 -4", "86 -60 4 90 -60 8", "76 -55 -8 84 -55 -6", "82 -60 -2 83 -55 -1", "75 -60 3 75 -55 3"}) {
			world.getServer().runCommand("fill " + rock + " minecraft:deepslate");
		}
		for (String block : new String[] {"68 -55 0 deepslate_diamond_ore", "69 -55 -6 deepslate_diamond_ore", "92 -55 3 deepslate_gold_ore",
				"91 -55 8 deepslate_redstone_ore", "78 -55 -12 deepslate_iron_ore", "79 -55 -11 deepslate_iron_ore", "86 -55 12 deepslate_lapis_ore",
				"72 -55 11 deepslate_redstone_ore", "68 -55 -3 deepslate_diamond_ore", "92 -55 -5 deepslate_gold_ore",
				"77 -55 10 deepslate_diamond_ore", "84 -55 11 deepslate_iron_ore", "86 -58 -9 deepslate_iron_ore", "85 -61 -9 deepslate_diamond_ore", "77 -60 -3 torch",
				"88 -59 6 torch", "80 -60 -30 torch", "89 -60 -6 chest"}) {
			world.getServer().runCommand("setblock " + block);
		}
		world.getServer().runCommand("summon minecraft:pig 76.5 -60 5.5 {NoAI:1b,Tags:[\"zocular_cave\"]}");
		world.getServer().runCommand("tp @p 80.5 -60 2.5 180 0");
		context.waitTicks(40);
		world.getConnection().waitForChunksRender();

		input.pressKey(Keybinds.RPG);
		context.waitTicks(60);
		world.getConnection().waitForChunksRender();
		check(TerrainCut.caveShown(), "underground, in a cave too big to be a room, only the cave around the player should show");
		check(!TerrainCut.hides(80, -61, 2) && !TerrainCut.hides(86, -58, -9), "the cave's floor and the ore in its back wall should stay");
		check(TerrainCut.hides(68, -55, 0) && TerrainCut.hides(77, -55, 10), "the ores in the rock around the cave should be hidden");
		check(TerrainCut.hides(95, -55, -11) && TerrainCut.hides(87, -56, 11), "caves that don't join the player's should be hidden");
		BlockState diamond = Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState();
		BlockState iron = Blocks.DEEPSLATE_IRON_ORE.defaultBlockState();
		check(TerrainCut.drawn(85, -61, -9, diamond).is(Blocks.DEEPSLATE), "an ore only touching the cave at a corner should be drawn as plain rock");
		check(TerrainCut.drawn(86, -58, -9, iron) == iron, "an ore in the cave's wall should still show");
		context.takeScreenshot("rpg-cave");

		// Digging on: the rock at the end of a freshly dug tunnel shows straight away, not a hole into the sky.
		check(TerrainCut.hides(67, -60, 1), "rock three blocks into the wall should be hidden");
		world.getServer().runCommand("fill 68 -60 1 69 -59 2 minecraft:air");
		context.waitTicks(10);
		check(!TerrainCut.hides(67, -60, 1), "the rock at the end of a freshly dug tunnel should show");
		world.getServer().runCommand("time set 18000");
		context.waitTicks(10);
		context.takeScreenshot("rpg-cave-night");
		world.getServer().runCommand("time set 6000");
		context.runOnClient(minecraft -> CameraControl.get().overhead().scroll(-4.0));
		context.waitTicks(60);
		world.getConnection().waitForChunksRender();
		context.takeScreenshot("rpg-cave-far");
		context.runOnClient(minecraft -> CameraControl.get().overhead().scroll(4.0));
		context.waitTicks(60);

		ZocularConfig.Rpg config = ZocularConfig.get().rpg;
		try {
			config.rooms = false;
			context.waitTicks(30);
			world.getConnection().waitForChunksRender();
			check(TerrainCut.lidShown() && !TerrainCut.roomShown(), "with the room view off the cut rock should be one plain lid");
			check(TerrainCut.drawn(68, -55, 0, diamond).is(Blocks.DEEPSLATE), "an ore in the lid should be drawn as plain rock");
			check(TerrainCut.drawn(87, -55, 11, Blocks.AIR.defaultBlockState()).is(Blocks.DEEPSLATE), "the lid should close over the other cave");
			check(TerrainCut.drawn(80, -55, 2, Blocks.AIR.defaultBlockState()).isAir(), "the lid should leave the player's own cave open");
			context.takeScreenshot("rpg-cave-rooms-off");
		} finally {
			config.rooms = true;
		}
		context.waitTicks(30);

		input.holdKeyFor(options -> options.keyUp, 70);
		context.waitTicks(30);
		world.getConnection().waitForChunksRender();
		check(TerrainCut.caveShown(), "walking into the tunnel should keep the cave view");
		context.takeScreenshot("rpg-cave-tunnel");

		input.pressKey(Keybinds.RPG);
		context.waitTicks(3);
		world.getServer().runCommand("kill @e[tag=zocular_cave]");
	}

	/**
	 * Chests, beds, signs and modded furniture are drawn apart from the chunk. In the room view the chest in the room
	 * gets the room's lights like the mobs do, and the chest on the cut-away roof is hidden with the roof.
	 */
	private static void roomBlockEntities(ClientGameTestContext context, TestSingleplayerContext world) {
		BlockPos inside = new BlockPos(-2, -60, 21);
		BlockPos onRoof = new BlockPos(0, -56, 20);
		world.getServer().runCommand("setblock -2 -60 21 minecraft:chest");
		world.getServer().runCommand("setblock 0 -56 20 minecraft:chest");
		context.waitTicks(30);
		check(TerrainCut.roomShown(), "the room view should stay on with a chest on the roof");
		BlockEntityRenderState roomChest = extractBlockEntity(context, inside);
		check(roomChest != null, "the chest in the room should be drawn");
		int light = roomChest.lightCoords;
		check(((light >> 4) & 15) >= 13 && ((light >> 20) & 15) == 15,
			"the chest in the room should get the room's lights, light " + Integer.toHexString(light));
		check(extractBlockEntity(context, onRoof) == null, "the chest on the cut-away roof should be hidden with it");
		world.getServer().runCommand("setblock -2 -60 21 minecraft:air");
		world.getServer().runCommand("setblock 0 -56 20 minecraft:air");
	}

	/**
	 * A door in the room's east wall. Standing in the open door (which counts as a wall) or just outside it, the old
	 * room finder gave up and the plain cut flashed up for a moment on the way in and out; the room should already
	 * show while the player is in the doorway, and go once they are outside.
	 */
	private static void roomDoorway(ClientGameTestContext context, TestSingleplayerContext world) {
		// The block building test left planks just inside where the door goes.
		world.getServer().runCommand("fill 2 -60 20 2 -59 20 minecraft:air");
		world.getServer().runCommand("setblock 3 -60 20 minecraft:oak_door[facing=west,half=lower,open=true]");
		world.getServer().runCommand("setblock 3 -59 20 minecraft:oak_door[facing=west,half=upper,open=true]");
		world.getServer().runCommand("tp @p 5.5 -60 20.5 90 0");
		context.waitTicks(30);
		check(!TerrainCut.roomShown(), "outside the door the room view should be off");
		world.getServer().runCommand("tp @p 3.5 -60 20.5 90 0");
		context.waitTicks(30);
		String state = context.computeOnClient(minecraft -> "feet " + minecraft.player.blockPosition().toShortString()
			+ " cut " + CameraControl.get().rpgCut() + " active " + TerrainCut.active() + " cave " + TerrainCut.caveShown()
			+ " lid " + TerrainCut.lidShown());
		check(TerrainCut.roomShown(), "standing in the open door the room behind it should show, " + state);
		check(!TerrainCut.hides(3, -60, 20) && !TerrainCut.hides(0, -61, 20), "the door and the room's floor should be drawn");
		check(TerrainCut.hides(8, -61, 20), "the ground outside should be hidden while in the doorway");
		context.takeScreenshot("rpg-room-doorway");
		world.getServer().runCommand("tp @p 0.5 -60 20.5 90 0");
		world.getServer().runCommand("setblock 3 -59 20 minecraft:stone");
		world.getServer().runCommand("setblock 3 -60 20 minecraft:stone");
		context.waitTicks(30);
		check(TerrainCut.roomShown(), "back inside the closed room the room view should stay");
	}

	/** What the block entity at this spot would be drawn with this frame, or null when it isn't drawn. */
	private static BlockEntityRenderState extractBlockEntity(ClientGameTestContext context, BlockPos pos) {
		return context.computeOnClient(minecraft -> {
			BlockEntity blockEntity = minecraft.level.getBlockEntity(pos);
			check(blockEntity != null, "there should be a block entity at " + pos);
			return minecraft.getBlockEntityRenderDispatcher().tryExtractRenderState(blockEntity, 1.0F, null, false);
		});
	}

	/**
	 * Only with Entity Culling installed (-PtestMods). It hides mobs and block entities it thinks are behind a wall by
	 * tracing through the world's real blocks, where the roof is still standing; a pig and a chest in the room the
	 * cutaway opens up must still be drawn. With the cutaway off the roof is drawn, so there they should be hidden,
	 * which also shows Entity Culling is really running.
	 */
	private static void entityCulling(ClientGameTestContext context, TestSingleplayerContext world) {
		if (!FabricLoader.getInstance().isModLoaded("entityculling")) {
			return;
		}
		BlockPos chest = new BlockPos(-1, -60, 18);
		world.getServer().runCommand("summon minecraft:pig 1.5 -60 18.5 {NoAI:1b,Tags:[\"zocular_culling\"]}");
		world.getServer().runCommand("setblock -1 -60 18 minecraft:chest");
		ZocularConfig.Rpg config = ZocularConfig.get().rpg;
		try {
			config.cutaway = false;
			context.waitTicks(30);
			check(culled(context, chest, false) && culled(context, chest, true),
				"with the cutaway off Entity Culling should hide the pig and the chest under the roof");
			config.cutaway = true;
			context.waitTicks(40);
			check(TerrainCut.roomShown(), "the room view should be back");
			check(!culled(context, chest, false), "Entity Culling must not hide a mob in the room the cutaway opens up");
			check(!culled(context, chest, true), "Entity Culling must not hide a block entity in the room");
			context.takeScreenshot("rpg-room-entity-culling");
		} finally {
			config.cutaway = true;
			world.getServer().runCommand("kill @e[tag=zocular_culling]");
			world.getServer().runCommand("setblock -1 -60 18 minecraft:air");
		}
	}

	/** Entity Culling's culled flag for the test pig, or the chest's block entity. */
	private static boolean culled(ClientGameTestContext context, BlockPos chest, boolean blockEntity) {
		return context.computeOnClient(minecraft -> {
			Object target = blockEntity ? minecraft.level.getBlockEntity(chest) : null;
			if (!blockEntity) {
				for (Entity entity : minecraft.level.entitiesForRendering()) {
					if (entity instanceof Pig) {
						target = entity;
					}
				}
			}
			check(target != null, "the test " + (blockEntity ? "chest" : "pig") + " should be there");
			try {
				return (Boolean) target.getClass().getMethod("isCulled").invoke(target);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError("Entity Culling's culled flag is missing", e);
			}
		});
	}

	/**
	 * League mode: right-click walks there, Shift + right-click builds, the Free camera pans at the screen edge and
	 * comes back on middle-click, and Auto-turn swings round behind the way you walk.
	 */
	private static void league(ClientGameTestContext context, TestInput input, TestSingleplayerContext world) {
		world.getServer().runCommand("gamemode creative @a");
		world.getServer().runCommand("tp @p 0.5 -60 30.5 0 10");
		world.getServer().runCommand("clear @p");
		world.getServer().runCommand("give @p minecraft:oak_planks 16");
		input.pressKey(options -> options.keyHotbarSlots[0]);
		ZocularConfig.get().overhead.leagueCamera = ZocularConfig.LeagueCamera.FOLLOW;
		context.waitTicks(10);

		input.pressKey(Keybinds.LEAGUE);
		context.waitTicks(30);
		check(CameraControl.get().leagueActive(), "League mode should be on");

		// Right-click the ground a few blocks away: the player walks there by themselves.
		double[] spot = project(context, new Vec3(4.5, -60.0, 34.5));
		input.setCursorPos(spot[0], spot[1]);
		context.waitTicks(3);
		input.pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		context.waitTicks(8);
		check(CameraControl.get().overhead().walkMarker() != null, "right-click should set a place to walk to");
		context.takeScreenshot("league-walking");
		context.waitTicks(60);
		Vec3 at = context.computeOnClient(minecraft -> minecraft.player.position());
		double off = Math.hypot(at.x - 4.5, at.z - 34.5);
		check(off < 1.0, "the player should have walked to the clicked spot, still " + off + " away");
		check(CameraControl.get().overhead().walkMarker() == null, "walking should stop on arrival");
		check(context.computeOnClient(minecraft -> minecraft.level.getBlockState(new BlockPos(4, -60, 34)).isAir()), "a plain right-click must not place a block");

		// Shift + right-click builds instead of walking.
		double[] buildSpot = project(context, new Vec3(6.5, -60.0, 34.5));
		input.setCursorPos(buildSpot[0], buildSpot[1]);
		context.waitTicks(3);
		input.holdKey(options -> options.keyShift);
		context.waitTicks(2);
		input.pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		context.waitTicks(4);
		input.releaseKey(options -> options.keyShift);
		check(context.computeOnClient(minecraft -> minecraft.level.getBlockState(new BlockPos(6, -60, 34)).is(Blocks.OAK_PLANKS)), "Shift + right-click should place a block");
		check(CameraControl.get().overhead().walkMarker() == null, "Shift + right-click must not start walking");

		// R: Free camera. Pushing the cursor to the right edge pans; the player stays put.
		input.pressKey(Keybinds.NEXT_SHOT);
		context.waitTicks(20);
		check(CameraControl.get().overhead().camera() == ZocularConfig.LeagueCamera.FREE, "R should switch to the Free camera");
		Vec3 cameraBefore = context.computeOnClient(minecraft -> minecraft.gameRenderer.mainCamera().position());
		Vec3 playerBefore = context.computeOnClient(minecraft -> minecraft.player.position());
		double[] screen = context.computeOnClient(minecraft -> new double[] {minecraft.getWindow().getScreenWidth(), minecraft.getWindow().getScreenHeight()});
		input.setCursorPos(screen[0] - 1.0, screen[1] / 2.0);
		context.waitTicks(30);
		Vec3 cameraAfter = context.computeOnClient(minecraft -> minecraft.gameRenderer.mainCamera().position());
		check(cameraAfter.distanceTo(cameraBefore) > 3.0, "the Free camera should pan at the screen edge, moved " + cameraAfter.distanceTo(cameraBefore));
		check(context.computeOnClient(minecraft -> minecraft.player.position()).distanceTo(playerBefore) < 0.2, "panning must not move the player");
		input.setCursorPos(screen[0] / 2.0, screen[1] / 2.0);
		context.waitTicks(2);
		context.takeScreenshot("league-free");

		// Middle-click brings it back over the player.
		input.pressMouse(InputConstants.MOUSE_BUTTON_MIDDLE);
		context.waitTicks(40);
		double back = context.computeOnClient(minecraft -> minecraft.gameRenderer.mainCamera().position().distanceTo(cameraBefore));
		check(back < 1.5, "middle-click should bring the camera back, still " + back + " away");

		// R again: Auto-turn. Walking off to the side swings the camera round.
		input.pressKey(Keybinds.NEXT_SHOT);
		context.waitTicks(10);
		check(CameraControl.get().overhead().camera() == ZocularConfig.LeagueCamera.AUTO_TURN, "R should switch to Auto-turn");
		float yawBefore = CameraControl.get().overhead().yaw();
		input.setCursorPos(screen[0] * 0.9, screen[1] * 0.5);
		context.waitTicks(3);
		input.pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		context.waitTicks(40);
		float turned = Math.abs(net.minecraft.util.Mth.wrapDegrees(CameraControl.get().overhead().yaw() - yawBefore));
		check(turned > 15.0F, "Auto-turn should swing the camera behind the walk, turned " + turned);
		context.takeScreenshot("league-auto-turn");

		input.pressKey(Keybinds.LEAGUE);
		context.waitTicks(3);
		check(CameraControl.get().mode() == CameraControl.Mode.NONE, "League mode should be off");
		ZocularConfig.get().overhead.leagueCamera = ZocularConfig.LeagueCamera.FOLLOW;
		world.getServer().runCommand("clear @p");
	}

	/** Where a world point lands on screen, in window pixels, using the camera the game actually rendered. */
	private static double[] project(ClientGameTestContext context, Vec3 point) {
		return context.computeOnClient(minecraft -> {
			Camera camera = minecraft.gameRenderer.mainCamera();
			Vec3 forward = new Vec3(camera.forwardVector().x(), camera.forwardVector().y(), camera.forwardVector().z());
			Vec3 up = new Vec3(camera.upVector().x(), camera.upVector().y(), camera.upVector().z());
			Vec3 right = new Vec3(-camera.leftVector().x(), -camera.leftVector().y(), -camera.leftVector().z());
			Vec3 offset = point.subtract(camera.position());
			double depth = offset.dot(forward);
			double width = minecraft.getWindow().getScreenWidth();
			double height = minecraft.getWindow().getScreenHeight();
			double tan = Math.tan(Math.toRadians(camera.getFov()) / 2.0);
			double x = offset.dot(right) / (depth * tan * width / height);
			double y = offset.dot(up) / (depth * tan);
			return new double[] {(x + 1.0) / 2.0 * width, (1.0 - y) / 2.0 * height};
		});
	}

	private static void cinematic(ClientGameTestContext context, TestInput input) {
		input.pressKey(Keybinds.CINEMATIC);
		context.waitTicks(40);
		check(CameraControl.get().mode() == CameraControl.Mode.CINEMATIC, "cinematic camera should be active");
		check(context.computeOnClient(minecraft -> minecraft.gui.hud.isHidden()), "cinematic camera hides the HUD");
		context.takeScreenshot("cinematic");

		input.pressKey(Keybinds.NEXT_SHOT);
		context.waitTicks(10);
		context.takeScreenshot("cinematic-next-shot");

		input.holdKeyFor(options -> options.keyUp, 40);
		context.takeScreenshot("cinematic-walking");

		input.pressKey(Keybinds.CINEMATIC);
		context.waitTicks(45);
		check(CameraControl.get().mode() == CameraControl.Mode.NONE, "cinematic camera should have finished leaving");
		check(context.computeOnClient(minecraft -> minecraft.options.getCameraType()) == CameraType.FIRST_PERSON, "first person should be restored");
		check(!context.computeOnClient(minecraft -> minecraft.gui.hud.isHidden()), "the HUD should be visible again");
	}

	private static void shoulder(ClientGameTestContext context, TestInput input) {
		context.runOnClient(minecraft -> {
			ZocularConfig.get().thirdPerson.shoulder = ZocularConfig.Shoulder.RIGHT;
			minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
		});
		context.waitTicks(5);
		context.takeScreenshot("shoulder");
		context.runOnClient(minecraft -> {
			ZocularConfig.get().thirdPerson.shoulder = ZocularConfig.Shoulder.CENTER;
			minecraft.options.setCameraType(CameraType.FIRST_PERSON);
		});
	}

	private static void hudEditor(ClientGameTestContext context, TestInput input) {
		context.setScreen(() -> new HudEditorScreen(null));
		context.waitTicks(4);
		context.takeScreenshot("hud-editor");

		// Drag the zoom indicator from the top right corner to the top middle.
		int[] gui = context.computeOnClient(minecraft -> new int[] {
			minecraft.getWindow().getGuiScaledWidth(), minecraft.getWindow().getScreenWidth()
		});
		double scale = gui[1] / (double) gui[0];
		input.setCursorPos((gui[0] - 14) * scale, 12 * scale);
		input.holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTick();
		for (int i = 0; i < 10; i++) {
			input.moveCursor(-(gui[0] / 2.0 - 30) * scale / 10.0, 2 * scale);
			context.waitTick();
		}
		input.releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
		ZocularConfig.HudPosition moved = context.computeOnClient(minecraft -> ZocularConfig.get().hud.positions.get("zoom"));
		check(moved != null && moved.anchor == ZocularConfig.Anchor.TOP, "dragging should move the zoom indicator to the top middle, got "
			+ (moved == null ? "nothing" : moved.anchor));
		context.takeScreenshot("hud-editor-moved");

		input.pressMouse(InputConstants.MOUSE_BUTTON_RIGHT);
		context.waitTicks(2);
		check(!context.computeOnClient(minecraft -> ZocularConfig.get().hud.positions.containsKey("zoom")), "right-click should reset it");
		input.pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(2);
	}

	/** Bindings left on the 2.0 defaults (Z and K) are moved to C and F4 on the first tick. */
	private static void checkDefaultKeys(ClientGameTestContext context) {
		int zoom = context.computeOnClient(minecraft -> KeyMappingHelper.getBoundKeyOf(Keybinds.ZOOM).getValue());
		int freecam = context.computeOnClient(minecraft -> KeyMappingHelper.getBoundKeyOf(Keybinds.FREECAM).getValue());
		check(zoom == InputConstants.KEY_C, "zoom should be bound to C, got " + zoom);
		check(freecam == InputConstants.KEY_F4, "freecam should be bound to F4, got " + freecam);
		int rpg = context.computeOnClient(minecraft -> KeyMappingHelper.getBoundKeyOf(Keybinds.RPG).getValue());
		check(rpg == InputConstants.KEY_0, "the RPG view should be bound to 0, got " + rpg);
	}

	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
}
