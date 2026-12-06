package com.spicesfire.sayitenglish.client;

import com.spicesfire.sayitenglish.Config;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}

/**
 * 1.3.6: SayIt's menus drawn on a dark panel with a coloured frame, in the colour the player picks (Settings › Display
 * › Menu colour). The panel is drawn as part of the background, under the buttons, so it never dims them.
 */
public final class UiTheme {
	private UiTheme() {
	}

	public static final String[] THEMES = {"gold", "violet", "green", "blue", "red"};

	/** The accent colour: titles and the frame. */
	public static int accent() {
		return switch (Config.get().menuTheme) {
			case "violet" -> 0xFFB79CFF;
			case "green" -> 0xFF72E08E;
			case "blue" -> 0xFF72BEFF;
			case "red" -> 0xFFFF7E70;
			default -> 0xFFFFC94A;
		};
	}

	/** The same colour, see-through (for lines inside the panel). */
	public static int accentSoft() {
		return (accent() & 0x00FFFFFF) | 0x70000000;
	}

	//? if >=26.1 {
	public static void panel(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2) {
	//?} else {
	/*public static void panel(GuiGraphics g, int x1, int y1, int x2, int y2) {
	*///?}
		ClientCompat.fill(g, x1, y1, x2, y2, 0xC00C0C14);
		int a = accentSoft();
		ClientCompat.fill(g, x1, y1, x2, y1 + 1, a);
		ClientCompat.fill(g, x1, y2 - 1, x2, y2, a);
		ClientCompat.fill(g, x1, y1, x1 + 1, y2, a);
		ClientCompat.fill(g, x2 - 1, y1, x2, y2, a);
		if (Config.get().holidays && com.spicesfire.sayitenglish.Holiday.season()) {
			snow(g, x1 + 2, y1 + 2, x2 - 2, y2 - 2);
		}
	}

	/** 1.3.6: a few snowflakes drifting down inside the panel in the winter season (under the buttons). */
	//? if >=26.1 {
	private static void snow(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2) {
	//?} else {
	/*private static void snow(GuiGraphics g, int x1, int y1, int x2, int y2) {
	*///?}
		int w = x2 - x1, h = y2 - y1;
		if (w < 8 || h < 8) {
			return;
		}
		long t = System.currentTimeMillis();
		for (int i = 0; i < 28; i++) {
			int seed = i * 7919 + 13;
			int speed = 9 + seed % 13; // pixels a second
			int size = seed % 5 == 0 ? 2 : 1;
			int y = (int) ((t * speed / 1000 + seed * 31) % h);
			int sway = (int) Math.round(Math.sin((t / 900.0) + i) * 3);
			int x = Math.floorMod(seed * 17 + sway, w);
			ClientCompat.fill(g, x1 + x, y1 + y, x1 + x + size, y1 + y + size, size == 2 ? 0x90FFFFFF : 0x60FFFFFF);
		}
	}

	/** A thin line across the panel, e.g. under the tabs. */
	//? if >=26.1 {
	public static void line(GuiGraphicsExtractor g, int x1, int x2, int y) {
	//?} else {
	/*public static void line(GuiGraphics g, int x1, int x2, int y) {
	*///?}
		ClientCompat.fill(g, x1, y, x2, y + 1, accentSoft());
	}
}
