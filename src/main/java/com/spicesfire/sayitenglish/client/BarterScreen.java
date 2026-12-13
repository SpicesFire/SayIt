package com.spicesfire.sayitenglish.client;

import java.util.ArrayList;
import java.util.List;

import com.spicesfire.sayitenglish.Barter;
import com.spicesfire.sayitenglish.ChallengeManager;
import com.spicesfire.sayitenglish.Packets;
import com.spicesfire.sayitenglish.platform.ClientPlatform;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}

/**
 * 1.3.6: "What do you want?" — the barter items a piglin can be asked for. Picking one starts a question: say its
 * name in the learned language, and that piglin is more likely to throw it (the chance is shown on each button).
 */
public class BarterScreen extends Screen {
	private static final int COLS = 4, BW = 96, BH = 20, GAP = 4;
	private final int piglin;
	private final List<String> items = new ArrayList<>(Barter.ITEMS.keySet());

	public BarterScreen(int piglinEntityId) {
		super(Component.translatable("sayitenglish.barter.title"));
		this.piglin = piglinEntityId;
	}

	private int left() {
		return this.width / 2 - (COLS * BW + (COLS - 1) * GAP) / 2;
	}

	private int top() {
		int rows = (items.size() + COLS - 1) / COLS;
		return Math.max(40, this.height / 2 - (rows * (BH + GAP)) / 2);
	}

	@Override
	protected void init() {
		int x0 = left(), y0 = top();
		for (int i = 0; i < items.size(); i++) {
			String id = items.get(i);
			Item item = ChallengeManager.item(id);
			if (item == null) {
				continue;
			}
			String name = new ItemStack(item).getHoverName().getString();
			String label = name + "  +" + Barter.bonus(id) + "%";
			while (label.length() > 6 && this.font.width(label) > BW - 8) {
				name = name.substring(0, name.length() - 1);
				label = name + "…  +" + Barter.bonus(id) + "%";
			}
			int x = x0 + (i % COLS) * (BW + GAP), y = y0 + (i / COLS) * (BH + GAP);
			this.addRenderableWidget(Button.builder(Component.literal(label), b -> {
				if (ClientPlatform.I.serverHasChannel(Packets.Wish.TYPE)) {
					ClientPlatform.I.sendToServer(new Packets.Wish(piglin, id));
				}
				onClose();
			}).bounds(x, y, BW, BH).build());
		}
		int rows = (items.size() + COLS - 1) / COLS;
		this.addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
				.bounds(this.width / 2 - 60, y0 + rows * (BH + GAP) + 6, 120, 20).build());
	}

	@Override
	public boolean isPauseScreen() {
		return false;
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
		int cx = this.width / 2, y = top();
		ClientCompat.centered(g, this.font, this.title.getString(), cx, y - 28, UiTheme.accent());
		ClientCompat.centered(g, this.font, net.minecraft.locale.Language.getInstance().getOrDefault("sayitenglish.barter.hint"), cx, y - 14, 0xFF9A9AAA);
	}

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
		int w = COLS * BW + (COLS - 1) * GAP, rows = (items.size() + COLS - 1) / COLS;
		int x = left(), y = top();
		UiTheme.panel(g, x - 8, y - 36, x + w + 8, y + rows * (BH + GAP) + 32);
	}
}
