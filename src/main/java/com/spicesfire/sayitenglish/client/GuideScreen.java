package com.spicesfire.sayitenglish.client;

import java.util.ArrayList;
import java.util.List;

import com.spicesfire.sayitenglish.Config;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}

/**
 * A short guide shown once, after the language is chosen (and any time from Settings › Advanced): how questions
 * work, the keys, the Pocket Dictionary and the rewards. Four pages, Back / Next.
 */
public class GuideScreen extends Screen {
	private static final String[] PAGES = {"say", "keys", "dictionary", "rewards"};
	/** The keys page: SayIt's keys in the order a new player needs them. */
	private static final String[] KEYS = {"type", "listen", "listen_slow", "compare", "look", "dictionary", "pause", "settings"};
	private static final int W = 300;

	private final Screen parent;
	private int page;

	public GuideScreen(Screen parent) {
		super(Component.translatable("sayitenglish.guide.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		int cx = this.width / 2;
		int y = Math.min(this.height - 28, this.height / 2 + 92);
		if (page > 0) {
			this.addRenderableWidget(Button.builder(Component.translatable("sayitenglish.guide.back"), b -> turn(-1))
					.bounds(cx - 154, y, 100, 20).build());
		}
		boolean last = page == PAGES.length - 1;
		this.addRenderableWidget(Button.builder(Component.translatable(last ? "sayitenglish.guide.start" : "sayitenglish.guide.next"),
				b -> {
					if (last) {
						onClose();
					} else {
						turn(1);
					}
				}).bounds(cx + 54, y, 100, 20).build());
		if (!last) {
			this.addRenderableWidget(Button.builder(Component.translatable("sayitenglish.guide.skip"), b -> onClose())
					.bounds(cx - 50, y, 100, 20).build());
		}
	}

	private void turn(int by) {
		page = Math.max(0, Math.min(PAGES.length - 1, page + by));
		this.clearWidgets();
		this.init();
	}

	@Override
	public void onClose() {
		Config c = Config.get();
		if (!c.guideSeen) {
			c.guideSeen = true;
			Config.save(c);
		}
		ClientCompat.openScreen(this.minecraft, parent);
	}

	/** The key a SayIt action is on now (the player may have moved it). */
	private static String keyName(String id) {
		for (KeyMapping k : Minecraft.getInstance().options.keyMappings) {
			if (k.getName().equals("key.sayitenglish." + id)) {
				return k.getTranslatedKeyMessage().getString();
			}
		}
		return "?";
	}

	/** Word wrap; a word wider than the line (Chinese, Japanese: no spaces) is broken by characters. */
	private List<String> wrap(String text, int width) {
		List<String> lines = new ArrayList<>();
		for (String para : text.split("\n")) {
			StringBuilder line = new StringBuilder();
			for (String word : para.split(" ")) {
				String tryLine = line.length() == 0 ? word : line + " " + word;
				if (this.font.width(tryLine) <= width) {
					line.setLength(0);
					line.append(tryLine);
					continue;
				}
				if (line.length() > 0) {
					lines.add(line.toString());
					line.setLength(0);
				}
				for (int i = 0; i < word.length(); ) {
					int end = word.offsetByCodePoints(i, 1);
					if (line.length() > 0 && this.font.width(line + word.substring(i, end)) > width) {
						lines.add(line.toString());
						line.setLength(0);
					}
					line.append(word, i, end);
					i = end;
				}
			}
			lines.add(line.toString());
		}
		return lines;
	}

	@Override
	public boolean isPauseScreen() {
		return true;
	}

	@Override
	//? if >=26.4 {
	/*public void extractRenderState(GuiGraphicsExtractor g) {
		super.extractRenderState(g);
		int mouseX = g.mouseX(), mouseY = g.mouseY();
		float partialTick = g.partialTicks();
	*///?} elif >=26.1 {
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(g, mouseX, mouseY, partialTick);
	//?} elif >=1.20.2 {
	/*public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		super.render(g, mouseX, mouseY, partialTick);
	*///?} else {
	/*public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		this.renderBackground(g);
		super.render(g, mouseX, mouseY, partialTick);
	*///?}
		int cx = this.width / 2;
		int x = cx - W / 2;
		int top = Math.max(12, this.height / 2 - 100);
		ClientCompat.fill(g, x - 8, top - 8, x + W + 8, Math.min(this.height - 34, this.height / 2 + 86), 0xD0101018);
		String name = PAGES[page];
		ClientCompat.centered(g, this.font, I18n.get("sayitenglish.guide." + name + ".title") + "  (" + (page + 1) + "/"
				+ PAGES.length + ")", cx, top, 0xFFFFC845);
		int y = top + 16;
		if (name.equals("keys")) {
			for (String k : KEYS) {
				ClientCompat.text(g, this.font, "[" + keyName(k) + "]", x, y, 0xFF7FD3FF);
				ClientCompat.text(g, this.font, I18n.get("key.sayitenglish." + k), x + 64, y, 0xFFFFFFFF);
				y += 12;
			}
			y += 4;
		}
		for (String line : wrap(I18n.get("sayitenglish.guide." + name + ".text"), W)) {
			ClientCompat.text(g, this.font, line, x, y, 0xFFE0E0E8);
			y += 11;
		}
	}
}
