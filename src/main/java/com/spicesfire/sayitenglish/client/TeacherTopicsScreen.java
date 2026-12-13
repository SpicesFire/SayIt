package com.spicesfire.sayitenglish.client;

import com.spicesfire.sayitenglish.Config;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}

/** 1.3.5: what the talking teacher says things about, each switched on or off (Settings › Display). */
public class TeacherTopicsScreen extends Screen {
	private final Screen previous;

	public TeacherTopicsScreen(Screen previous) {
		super(Component.translatable("sayitenglish.topics.title"));
		this.previous = previous;
	}

	private static Component onOff(boolean b) {
		return CommonComponents.optionStatus(b);
	}

	@Override
	protected void init() {
		Config c = Config.get();
		int x = this.width / 2 - 150, y = Math.max(40, this.height / 2 - 70);
		String[] keys = {"weather", "items", "moves", "rides", "food"};
		for (int i = 0; i < keys.length; i++) {
			String k = keys[i];
			this.addRenderableWidget(Button.builder(label(k), b -> {
				switch (k) {
					case "weather" -> c.talkWeather = !c.talkWeather;
					case "items" -> c.talkItems = !c.talkItems;
					case "moves" -> c.talkMoves = !c.talkMoves;
					case "rides" -> c.talkRides = !c.talkRides;
					default -> c.talkFood = !c.talkFood;
				}
				b.setMessage(label(k));
			}).bounds(x, y + i * 24, 300, 20).build());
		}
		this.addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose()).bounds(x + 75, y + keys.length * 24 + 8, 150, 20).build());
	}

	private static Component label(String k) {
		Config c = Config.get();
		boolean on = switch (k) {
			case "weather" -> c.talkWeather;
			case "items" -> c.talkItems;
			case "moves" -> c.talkMoves;
			case "rides" -> c.talkRides;
			default -> c.talkFood;
		};
		return Component.translatable("sayitenglish.topics." + k, onOff(on));
	}

	@Override
	public void onClose() {
		Config.save(Config.get());
		ClientCompat.openScreen(this.minecraft, previous);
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
		drawFrame(g);
		super.render(g, mouseX, mouseY, partialTick);
	*///?}
		ClientCompat.centered(g, this.font, this.title.getString(), this.width / 2, Math.max(40, this.height / 2 - 70) - 20, UiTheme.accent());
	}

	// 1.3.6: the themed panel, drawn with the background so the buttons stay on top of it
	//? if >=26.4 {
	/*@Override
	public void extractBackground(GuiGraphicsExtractor g) {
		super.extractBackground(g);
		drawFrame(g);
	}

	private void drawFrame(GuiGraphicsExtractor g) {
	*///?} elif >=26.1 {
	@Override
	public void extractBackground(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
		super.extractBackground(g, mouseX, mouseY, partialTick);
		drawFrame(g);
	}

	private void drawFrame(GuiGraphicsExtractor g) {
	//?} elif >=1.20.2 {
	/*@Override
	public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
		super.renderBackground(g, mouseX, mouseY, partialTick);
		drawFrame(g);
	}

	private void drawFrame(GuiGraphics g) {
	*///?} else {
	/*private void drawFrame(GuiGraphics g) {
	*///?}
		int cx = this.width / 2, y = Math.max(40, this.height / 2 - 70);
		UiTheme.panel(g, cx - 158, y - 30, cx + 158, y + 5 * 24 + 36);
	}
}
