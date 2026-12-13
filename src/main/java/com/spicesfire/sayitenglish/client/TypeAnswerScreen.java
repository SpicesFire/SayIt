package com.spicesfire.sayitenglish.client;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}
//? if >=1.21.9 {
import net.minecraft.client.input.KeyEvent;
//?}

/**
 * Type the answer instead of saying it (no microphone, a noisy room, or just practising spelling).
 * The challenge timer is paused while this screen is open.
 */
public class TypeAnswerScreen extends Screen {
	private EditBox box;

	public TypeAnswerScreen() {
		// "Type it in Ukrainian": the language being learned
		super(Component.translatable("sayitenglish.type.title_lang",
				Component.translatable("sayitenglish.lang." + Words.learning().code())));
	}

	@Override
	protected void init() {
		ChallengeSession.pause(true);
		int x = this.width / 2 - 120;
		int y = this.height / 2 - 10;
		box = new EditBox(this.font, x, y, 240, 20, Component.translatable("sayitenglish.type.title"));
		box.setMaxLength(200);
		this.addRenderableWidget(box);
		this.addRenderableWidget(Button.builder(Component.translatable("sayitenglish.type.check"), b -> submit())
				.bounds(x, y + 26, 118, 20).build());
		this.addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), b -> onClose())
				.bounds(x + 122, y + 26, 118, 20).build());
		this.setInitialFocus(box);
	}

	private void submit() {
		if (ChallengeSession.current != null && ChallengeSession.prompt != null && !box.getValue().isBlank()) {
			ChallengeSession.offer(box.getValue(), ChallengeSession.prompt.target());
		}
		onClose();
	}

	@Override
	//? if >=1.21.9 {
	public boolean keyPressed(KeyEvent e) {
		if (e.key() == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN || e.key() == com.mojang.blaze3d.platform.InputConstants.KEY_NUMPADENTER) { // Enter / keypad Enter
			submit();
			return true;
		}
		return super.keyPressed(e);
	}
	//?} else {
	/*public boolean keyPressed(int key, int scan, int mods) {
		if (key == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN || key == com.mojang.blaze3d.platform.InputConstants.KEY_NUMPADENTER) {
			submit();
			return true;
		}
		return super.keyPressed(key, scan, mods);
	}
	*///?}

	@Override
	public void removed() {
		ChallengeSession.pause(false);
		super.removed();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		ClientCompat.openScreen(this.minecraft, null);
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
		int cx = this.width / 2, y = this.height / 2 - 10;
		ClientCompat.centered(g, this.font, this.title.getString(), cx, y - 40, 0xFFFFC94A);
		if (ChallengeSession.prompt != null) {
			boolean recall = !Words.gameIsTarget();
			String ask = recall ? ChallengeSession.prompt.nativeText() : ChallengeSession.prompt.target();
			ClientCompat.centered(g, this.font, ask, cx, y - 24, 0xFFFFFFFF);
		} else {
			ClientCompat.centered(g, this.font, I18n.get("sayitenglish.type.nothing"), cx, y - 24, 0xFFB8B8C8);
		}
	}
}
