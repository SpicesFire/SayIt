package com.spicesfire.sayitenglish.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.spicesfire.sayitenglish.SayIt;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.ItemStack;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}

/**
 * Client calls whose shape changed between versions, in one place: drawing (26.x {@code GuiGraphicsExtractor}
 * vs {@code GuiGraphics}), scaling (Matrix3x2f stack since 1.21.6, PoseStack before), screens and keys.
 */
public final class ClientCompat {
	private ClientCompat() {
	}

	/** Arabic (or Hebrew) letters: such text is shaped and put right to left the way Minecraft does it for Arabic games. */
	public static boolean rightToLeft(String s) {
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if ((c >= 0x0590 && c <= 0x08FF) || (c >= 0xFB1D && c <= 0xFEFC)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Right-to-left text as it is seen: letters joined (ICU Arabic shaping, as Minecraft does for Arabic) and put in
	 * screen order, whatever language the game itself is in. Drawn as is, with no second reordering.
	 */
	static net.minecraft.util.FormattedCharSequence visual(String s) {
		String out = s;
		try {
			String shaped = new com.ibm.icu.text.ArabicShaping(com.ibm.icu.text.ArabicShaping.LETTERS_SHAPE).shape(s);
			com.ibm.icu.text.Bidi bidi = new com.ibm.icu.text.Bidi(shaped, com.ibm.icu.text.Bidi.LEVEL_DEFAULT_LTR);
			out = bidi.writeReordered(com.ibm.icu.text.Bidi.DO_MIRRORING);
		} catch (Exception e) {
			// left as written
		}
		return net.minecraft.util.FormattedCharSequence.forward(out, net.minecraft.network.chat.Style.EMPTY);
	}

	/** Width of a line as drawn (joined Arabic letters are narrower than the separate ones). */
	public static int width(Font font, String s) {
		return rightToLeft(s) ? font.width(visual(s)) : font.width(s);
	}

	//? if >=26.1 {
	public static void text(GuiGraphicsExtractor g, Font font, String s, int x, int y, int color) {
		if (rightToLeft(s)) {
			g.text(font, visual(s), x, y, color, true);
			return;
		}
		g.text(font, s, x, y, color, true);
	}

	public static void centered(GuiGraphicsExtractor g, Font font, String s, int x, int y, int color) {
		if (rightToLeft(s)) {
			net.minecraft.util.FormattedCharSequence v = visual(s);
			g.text(font, v, x - font.width(v) / 2, y, color, true);
			return;
		}
		g.centeredText(font, s, x, y, color);
	}

	public static void item(GuiGraphicsExtractor g, ItemStack stack, int x, int y) {
		g.item(stack, x, y);
	}

	public static void fill(GuiGraphicsExtractor g, int x1, int y1, int x2, int y2, int color) {
		g.fill(x1, y1, x2, y2, color);
	}

	public static void push(GuiGraphicsExtractor g, float x, float y, float scale) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
	}

	public static void pop(GuiGraphicsExtractor g) {
		g.pose().popMatrix();
	}
	//?} else {
	/*public static void text(GuiGraphics g, Font font, String s, int x, int y, int color) {
		if (rightToLeft(s)) {
			g.drawString(font, visual(s), x, y, color, true);
			return;
		}
		g.drawString(font, s, x, y, color, true);
	}

	public static void centered(GuiGraphics g, Font font, String s, int x, int y, int color) {
		if (rightToLeft(s)) {
			net.minecraft.util.FormattedCharSequence v = visual(s);
			g.drawString(font, v, x - font.width(v) / 2, y, color, true);
			return;
		}
		g.drawCenteredString(font, s, x, y, color);
	}

	public static void item(GuiGraphics g, ItemStack stack, int x, int y) {
		g.renderItem(stack, x, y);
	}

	public static void fill(GuiGraphics g, int x1, int y1, int x2, int y2, int color) {
		g.fill(x1, y1, x2, y2, color);
	}

	public static void push(GuiGraphics g, float x, float y, float scale) {
		//? if >=1.21.6 {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(scale, scale);
		//?} else {
		/^g.pose().pushPose();
		g.pose().translate(x, y, 0);
		g.pose().scale(scale, scale, 1);
		^///?}
	}

	public static void pop(GuiGraphics g) {
		//? if >=1.21.6 {
		g.pose().popMatrix();
		//?} else {
		/^g.pose().popPose();
		^///?}
	}
	*///?}

	/** Opens a web page or a folder (file: URI) with the system's own program. */
	public static void openLink(String uri) {
		try {
			//? if >=26.3 {
			com.mojang.blaze3d.Blaze3D.openUri(java.net.URI.create(uri));
			//?} elif >=1.21.11 {
			/*net.minecraft.util.Util.getPlatform().openUri(uri);
			*///?} else {
			/*net.minecraft.Util.getPlatform().openUri(uri);
			*///?}
		} catch (RuntimeException e) {
			SayIt.LOGGER.warn("Could not open {}: {}", uri, e.toString());
		}
	}

	public static Screen currentScreen(Minecraft mc) {
		//? if >=26.2 {
		return mc.gui.screen();
		//?} else {
		/*return mc.screen;
		*///?}
	}

	public static void openScreen(Minecraft mc, Screen screen) {
		//? if >=26.2 {
		mc.gui.setScreen(screen);
		//?} else {
		/*mc.setScreen(screen);
		*///?}
	}

	//? if >=1.21.9 {
	/** The mod's key category; registering it twice throws, so it is made once and shared. */
	private static KeyMapping.Category category;

	private static KeyMapping.Category category() {
		if (category == null) {
			category = KeyMapping.Category.register(SayIt.id("main"));
		}
		return category;
	}
	//?}

	/** 1.3.7: is this keyboard key held right now (read from the window, so also while a screen is open)? */
	public static boolean keyHeld(int keyCode) {
		//? if >=26.3 {
		return InputConstants.isKeyDown(keyCode);
		//?} elif >=1.21.9 {
		/*return InputConstants.isKeyDown(Minecraft.getInstance().getWindow(), keyCode);
		*///?} else {
		/*return InputConstants.isKeyDown(Minecraft.getInstance().getWindow().getWindow(), keyCode);
		*///?}
	}

	/** A key mapping in the mod's own category. */
	public static KeyMapping key(String name, int keyCode) {
		//? if >=26.3 {
		return new KeyMapping(name, InputConstants.Type.KEYBOARD, keyCode, category());
		//?} elif >=1.21.9 {
		/*return new KeyMapping(name, InputConstants.Type.KEYSYM, keyCode, category());
		*///?} else {
		/*return new KeyMapping(name, InputConstants.Type.KEYSYM, keyCode, "key.category." + SayIt.MOD_ID + ".main");
		*///?}
	}
}
