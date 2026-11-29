package dev.bhored.zocular.gui;

import dev.bhored.zocular.Zocular;
import net.minecraft.client.gui.GuiGraphics;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.resources.ResourceLocation;
import dev.bhored.zocular.util.ARGB;

/**
 * Colors and shared drawing helpers. The blue accent and cool greys are taken from the Zocular logo.
 */
public final class Theme {
	public static final int ACCENT = 0xFF5CB3F2;
	public static final int ACCENT_BRIGHT = 0xFF82CBFF;
	public static final int ON_ACCENT = 0xFF0E1820;
	public static final int WARNING = 0xFFE9785E;
	public static final int TEXT = 0xFFD4E1F3;
	public static final int TEXT_MUTED = 0xFF8794A7;
	public static final int TEXT_FAINT = 0xFF5C646F;
	public static final int WINDOW = 0xF0121417;
	public static final int SIDEBAR = 0xFF0D0F11;
	public static final int SURFACE = 0xFF1B1E22;
	public static final int SURFACE_HOVER = 0xFF23272D;
	public static final int SURFACE_ACTIVE = 0xFF2C3138;
	public static final int TRACK = 0xFF333941;
	public static final int BORDER = 0x22FFFFFF;
	public static final int HUD_BACKGROUND = 0xC0121417;

	public static final ResourceLocation ROUNDED = Zocular.id("rounded");
	public static final ResourceLocation ROUNDED_OUTLINE = Zocular.id("rounded_outline");
	public static final ResourceLocation TOGGLE = Zocular.id("toggle");
	public static final ResourceLocation KNOB = Zocular.id("knob");
	public static final ResourceLocation TRACK_SPRITE = Zocular.id("track");
	public static final ResourceLocation SHADOW = Zocular.id("shadow");
	public static final ResourceLocation LOGO = Zocular.id("textures/gui/logo.png");
	public static final ResourceLocation VIGNETTE = Zocular.id("textures/gui/vignette.png");
	public static final int LOGO_WIDTH = 512;
	public static final int LOGO_HEIGHT = 112;

	private Theme() {
	}

	public static void box(GuiGraphics graphics, int x, int y, int width, int height, int color) {
		blitSprite(graphics, ROUNDED, x, y, width, height, color);
	}

	public static void outline(GuiGraphics graphics, int x, int y, int width, int height, int color) {
		blitSprite(graphics, ROUNDED_OUTLINE, x, y, width, height, color);
	}

	public static void shadow(GuiGraphics graphics, int x, int y, int width, int height, float strength) {
		blitSprite(graphics, SHADOW, x - 9, y - 7, width + 18, height + 20, ARGB.white(strength));
	}

	public static void sprite(GuiGraphics graphics, ResourceLocation sprite, int x, int y, int width, int height, int color) {
		blitSprite(graphics, sprite, x, y, width, height, color);
	}

	public static void logo(GuiGraphics graphics, int x, int y, int width, float alpha) {
		int height = Math.round(width * (float) LOGO_HEIGHT / LOGO_WIDTH);
		blit(graphics, LOGO, x, y, 0.0F, 0.0F, width, height, LOGO_WIDTH, LOGO_HEIGHT, LOGO_WIDTH, LOGO_HEIGHT, ARGB.white(alpha));
	}

	/** Just the "Z" from the logo, for tight spaces. */
	public static void logoMark(GuiGraphics graphics, int x, int y, int height) {
		int sourceWidth = 84;
		int width = Math.round(height * (float) sourceWidth / LOGO_HEIGHT);
		blit(graphics, LOGO, x, y, 0.0F, 0.0F, width, height, sourceWidth, LOGO_HEIGHT, LOGO_WIDTH, LOGO_HEIGHT, 0xFFFFFFFF);
	}

	/** A GUI sprite tinted with an ARGB colour; 1.21.1 tints through the shader colour. */
	public static void blitSprite(GuiGraphics graphics, ResourceLocation sprite, int x, int y, int width, int height, int color) {
		if (ARGB.alpha(color) <= 4 || width <= 0 || height <= 0) {
			return;
		}
		tint(graphics, color);
		graphics.blitSprite(sprite, x, y, width, height);
		untint(graphics);
	}

	/** A region of a texture drawn at a size, tinted with an ARGB colour. */
	public static void blit(GuiGraphics graphics, ResourceLocation texture, int x, int y, float u, float v, int width, int height,
			int sourceWidth, int sourceHeight, int textureWidth, int textureHeight, int color) {
		if (ARGB.alpha(color) <= 4 || width <= 0 || height <= 0) {
			return;
		}
		tint(graphics, color);
		graphics.blit(texture, x, y, width, height, u, v, sourceWidth, sourceHeight, textureWidth, textureHeight);
		untint(graphics);
	}

	private static void tint(GuiGraphics graphics, int color) {
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		graphics.setColor(ARGB.red(color) / 255.0F, ARGB.green(color) / 255.0F, ARGB.blue(color) / 255.0F, ARGB.alpha(color) / 255.0F);
	}

	private static void untint(GuiGraphics graphics) {
		graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
		RenderSystem.disableBlend();
	}

	public static int fade(int color, float alpha) {
		return ARGB.multiplyAlpha(color, alpha);
	}

	public static int mix(int from, int to, float t) {
		return ARGB.color(
			lerp(ARGB.alpha(from), ARGB.alpha(to), t),
			lerp(ARGB.red(from), ARGB.red(to), t),
			lerp(ARGB.green(from), ARGB.green(to), t),
			lerp(ARGB.blue(from), ARGB.blue(to), t)
		);
	}

	private static int lerp(int from, int to, float t) {
		return Math.round(from + (to - from) * t);
	}
}
