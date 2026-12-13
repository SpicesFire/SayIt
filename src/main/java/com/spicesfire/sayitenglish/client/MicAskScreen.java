package com.spicesfire.sayitenglish.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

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
 * 1.3.2: right after a new player picks a language, "Do you have a microphone?". Asked before anything is downloaded
 * or the microphone test opens; Escape does not skip it. The answer goes to the callback (true = has one).
 */
public class MicAskScreen extends Screen {
	private static final int W = 300;
	private final Consumer<Boolean> answer;

	public MicAskScreen(Consumer<Boolean> answer) {
		super(Component.translatable("sayitenglish.mic_ask.title"));
		this.answer = answer;
	}

	@Override
	protected void init() {
		int cx = this.width / 2;
		int y = Math.min(this.height - 28, this.height / 2 + 40);
		this.addRenderableWidget(Button.builder(Component.translatable("sayitenglish.mic_ask.yes"), b -> answer.accept(true))
				.bounds(cx - 154, y, 150, 20).build());
		this.addRenderableWidget(Button.builder(Component.translatable("sayitenglish.mic_ask.no"), b -> answer.accept(false))
				.bounds(cx + 4, y, 150, 20).build());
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
		List<String> lines = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String tryLine = line.length() == 0 ? word : line + " " + word;
			if (this.font.width(tryLine) <= W) {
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
				if (line.length() > 0 && this.font.width(line + word.substring(i, end)) > W) {
					lines.add(line.toString());
					line.setLength(0);
				}
				line.append(word, i, end);
				i = end;
			}
		}
		lines.add(line.toString());
		return lines;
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
		int top = Math.max(12, this.height / 2 - 50);
		ClientCompat.fill(g, x - 8, top - 8, x + W + 8, Math.min(this.height - 34, this.height / 2 + 34), 0xD0101018);
		ClientCompat.centered(g, this.font, this.title.getString(), cx, top, 0xFFFFC845);
		int y = top + 16;
		for (String l : wrap(I18n.get("sayitenglish.mic_ask.text"))) {
			ClientCompat.text(g, this.font, l, x, y, 0xFFE0E0E8);
			y += 11;
		}
	}
}
