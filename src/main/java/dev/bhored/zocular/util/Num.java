package dev.bhored.zocular.util;

/** Clamp helpers. Minecraft 26.4 removed Mth.clamp; unlike Math.clamp these never throw when min > max. */
public final class Num {
	private Num() {
	}

	public static float clamp(float value, float min, float max) {
		return value < min ? min : Math.min(value, max);
	}

	public static double clamp(double value, double min, double max) {
		return value < min ? min : Math.min(value, max);
	}

	public static int clamp(int value, int min, int max) {
		return value < min ? min : Math.min(value, max);
	}
}
