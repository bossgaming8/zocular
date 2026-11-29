package dev.bhored.zocular;

import dev.bhored.zocular.camera.CameraControl;
import dev.bhored.zocular.config.ZocularConfig;
import dev.bhored.zocular.gui.HudEditorScreen;
import dev.bhored.zocular.gui.SettingsScreen;
import dev.bhored.zocular.hud.Overlay;
import dev.bhored.zocular.util.Keys;
import java.util.function.Function;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Zocular implements ClientModInitializer {
	public static final String MOD_ID = "zocular";
	public static final Logger LOGGER = LoggerFactory.getLogger("Zocular");

	public static final String WEBSITE_URL = "https://www.bananasandwich.us";
	public static final String DISCORD_URL = "https://discord.gg/bananasandwich";
	public static final String ISSUES_URL = "https://github.com/bossgaming8/zocular/issues";
	public static final String DONATE_URL = "https://www.paypal.com/paypalme/BhoredM";

	private static @Nullable Function<Screen, Screen> pendingScreen;
	private static boolean keysChecked;

	@Override
	public void onInitializeClient() {
		Keybinds.register();
		ZocularConfig.load();
		Overlay.register();

		ClientTickEvents.END_CLIENT_TICK.register(Zocular::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> CameraControl.get().onDisconnect(client));
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> ZocularConfig.save());
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(
			ClientCommandManager.literal(MOD_ID)
				.executes(command -> open(SettingsScreen::new))
				.then(ClientCommandManager.literal("hud").executes(command -> open(HudEditorScreen::new)))
		));
	}

	// Opened on the next tick; the chat screen is still closing while a command runs.
	private static int open(Function<Screen, Screen> screen) {
		pendingScreen = screen;
		return 1;
	}

	private static void tick(Minecraft minecraft) {
		if (!keysChecked) {
			// Key bindings are only read from options.txt after mods initialize, so this waits for the first tick.
			keysChecked = true;
			Keybinds.migrateOldDefaults(minecraft);
		}
		if (pendingScreen != null) {
			minecraft.setScreen(pendingScreen.apply(minecraft.screen));
			pendingScreen = null;
		}
		if (Keys.pressed(Keybinds.SETTINGS)) {
			minecraft.setScreen(new SettingsScreen(null));
		}
		CameraControl.get().tick(minecraft);
	}

	public static ResourceLocation id(String path) {
		return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
	}

	public static String version() {
		return FabricLoader.getInstance().getModContainer(MOD_ID)
			.map(container -> container.getMetadata().getVersion().getFriendlyString())
			.map(version -> version.contains("+") ? version.substring(0, version.indexOf('+')) : version)
			.orElse("dev");
	}
}
