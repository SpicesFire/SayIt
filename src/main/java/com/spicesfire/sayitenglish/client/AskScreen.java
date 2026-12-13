package com.spicesfire.sayitenglish.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}

/**
 * 1.3.4: a question with a few lines of text and a row of buttons (the speech model download, setting up Piper).
 * Escape does not skip it; each button decides itself whether the screen closes.
 */
public class AskScreen extends Screen {
	public record Choice(Component label, Runnable action) {
	}

	private static final int W = 300;
	private final String text;
	private final List<Choice> choices;
	private List<String> lines = List.of();

	public AskScreen(Component title, String text, List<Choice> choices) {
		super(title);
		this.text = text;
		this.choices = choices;
	}

	@Override
	protected void init() {
		lines = new ArrayList<>();
		for (String paragraph : text.split("\n")) {
			lines.addAll(wrap(paragraph));
		}
		int n = choices.size();
		int gap = 4;
		// as wide as the longest label needs (translations are long), but never wider than the window
		int need = 0;
		for (Choice c : choices) {
			need = Math.max(need, this.font.width(c.label()) + 16);
		}
		int bw = Math.max((W + 16 - gap * (n - 1)) / n, need);
		bw = Math.min(bw, (this.width - 16 - gap * (n - 1)) / n);
		int x = this.width / 2 - (bw * n + gap * (n - 1)) / 2;
		int y = Math.min(this.height - 26, top() + 22 + lines.size() * 11);
		for (Choice c : choices) {
			this.addRenderableWidget(Button.builder(c.label(), b -> c.action().run()).bounds(x, y, bw, 20).build());
			x += bw + gap;
		}
	}

	private int top() {
		return Math.max(10, this.height / 2 - (lines.size() * 11 + 46) / 2);
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return false;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** Word wrap on spaces; a word wider than the line (no spaces in Chinese, Japanese) is broken by characters. */
	private List<String> wrap(String text) {
		List<String> out = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String tryLine = line.length() == 0 ? word : line + " " + word;
			if (this.font.width(tryLine) <= W) {
				line.setLength(0);
				line.append(tryLine);
				continue;
			}
			if (line.length() > 0) {
				out.add(line.toString());
				line.setLength(0);
			}
			for (int i = 0; i < word.length(); ) {
				int end = word.offsetByCodePoints(i, 1);
				if (line.length() > 0 && this.font.width(line + word.substring(i, end)) > W) {
					out.add(line.toString());
					line.setLength(0);
				}
				line.append(word, i, end);
				i = end;
			}
		}
		out.add(line.toString());
		return out;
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
		int top = top();
		// the panel ends above the buttons: drawn after them, it would dim them
		ClientCompat.fill(g, x - 8, top - 8, x + W + 8, Math.min(this.height - 30, top + 16 + lines.size() * 11 + 2), 0xD0101018);
		ClientCompat.centered(g, this.font, this.title.getString(), cx, top, 0xFFFFC845);
		int y = top + 16;
		for (String l : lines) {
			ClientCompat.text(g, this.font, l, x, y, 0xFFE0E0E8);
			y += 11;
		}
	}
}
