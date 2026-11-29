package dev.bhored.zocular.util;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.IdentityHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

public final class Keys {
	private static final Map<KeyMapping, Boolean> WAS_DOWN = new IdentityHashMap<>();

	private Keys() {
	}

	/**
	 * True once for each real press of the key. Minecraft counts the repeat signals a held key sends as extra
	 * clicks, so a toggle that reads clicks would flip on and off for as long as the key is held. This drains the
	 * queued clicks but only reports one when the key was up at the previous check.
	 */
	public static boolean pressed(KeyMapping mapping) {
		boolean clicked = false;
		while (mapping.consumeClick()) {
			clicked = true;
		}
		boolean down = down(mapping);
		Boolean wasDown = WAS_DOWN.put(mapping, down);
		return (clicked || down) && (wasDown == null || !wasDown);
	}

	/**
	 * Whether the key is down. 1.21.1 hands each key to only one binding, so a key shared with another binding
	 * (Zoom's C is also vanilla's Save Toolbar Activator) may never reach ours; outside menus this also reads the
	 * key itself, like newer versions do.
	 */
	public static boolean down(KeyMapping mapping) {
		if (mapping.isDown()) {
			return true;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.screen != null || minecraft.getOverlay() != null) {
			return false;
		}
		InputConstants.Key key = KeyBindingHelper.getBoundKeyOf(mapping);
		long window = minecraft.getWindow().getWindow();
		if (key.getType() == InputConstants.Type.KEYSYM) {
			return key.getValue() > 0 && InputConstants.isKeyDown(window, key.getValue());
		}
		if (key.getType() == InputConstants.Type.MOUSE) {
			return key.getValue() >= 0 && GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
		}
		return false;
	}

	/**
	 * Whether the key is physically held. Unlike {@link KeyMapping#isDown()} this ignores the toggle-sprint and
	 * toggle-crouch options, which matters when those keys steer the free camera instead of the player.
	 */
	public static boolean isHeld(KeyMapping mapping) {
		InputConstants.Key key = KeyBindingHelper.getBoundKeyOf(mapping);
		if (key.getType() == InputConstants.Type.KEYSYM) {
			return key.getValue() > 0 && InputConstants.isKeyDown(Minecraft.getInstance().getWindow().getWindow(), key.getValue());
		}
		return mapping.isDown();
	}
}
