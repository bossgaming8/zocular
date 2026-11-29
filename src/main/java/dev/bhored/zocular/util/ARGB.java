package dev.bhored.zocular.util;

/**
 * The colour helpers newer Minecraft keeps in {@code net.minecraft.util.ARGB}. 1.21.1 draws text with an alpha under
 * 4 as fully opaque, so faded colours never go below that.
 */
public final class ARGB {
	private static final int MIN_ALPHA = 4;

	private ARGB() {
	}

	public static int alpha(int color) {
		return color >>> 24;
	}

	public static int red(int color) {
		return color >> 16 & 0xFF;
	}

	public static int green(int color) {
		return color >> 8 & 0xFF;
	}

	public static int blue(int color) {
		return color & 0xFF;
	}

	public static int color(int alpha, int red, int green, int blue) {
		alpha = Math.max(MIN_ALPHA, Math.min(255, alpha));
		return alpha << 24 | (red & 0xFF) << 16 | (green & 0xFF) << 8 | blue & 0xFF;
	}

	public static int white(float alpha) {
		return color(Math.round(alpha * 255.0F), 255, 255, 255);
	}

	public static int multiplyAlpha(int color, float alpha) {
		return color(Math.round(alpha(color) * alpha), red(color), green(color), blue(color));
	}
}
