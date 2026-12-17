package dev.bhored.zocular.compat;

import java.util.function.Consumer;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;

/**
 * Sodium's "flawless frames" switch, through the shared {@code frex_flawless_frames} entrypoint (no Sodium classes
 * needed). While it is on, Sodium finishes every chunk rebuild before it draws the frame, instead of spreading them
 * over the next frames. The room view turns it on for a few frames when it switches into a room or out of one.
 */
public final class FlawlessFrames implements Consumer<Function<String, Consumer<Boolean>>> {
	private static @Nullable Consumer<Boolean> toggle;
	private static boolean active;

	@Override
	public void accept(Function<String, Consumer<Boolean>> provider) {
		toggle = provider.apply("zocular");
	}

	/** Turns it on or off; does nothing without Sodium (or another renderer that offers it). */
	public static void set(boolean on) {
		Consumer<Boolean> consumer = toggle;
		if (consumer != null && on != active) {
			active = on;
			consumer.accept(on);
		}
	}
}
