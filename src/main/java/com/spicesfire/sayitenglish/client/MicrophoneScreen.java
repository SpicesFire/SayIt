package com.spicesfire.sayitenglish.client;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import com.spicesfire.sayitenglish.Config;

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
 * Pick the recording device from a list. While the screen is open the chosen microphone is opened for a
 * live level test ("speak now" — the bar should move), so the player can tell which one actually hears them.
 * The choice is saved immediately.
 */
public class MicrophoneScreen extends Screen {
	private static final int PER_PAGE = 6;
	private final Screen previous;
	private final Consumer<String> onPick;
	private final List<String> devices = new ArrayList<>();
	private String chosen;
	private int page;
	/** Did this screen open the microphone (and so must close it)? */
	private boolean testing;
	private boolean testFailed;

	public MicrophoneScreen(Screen previous, String current, Consumer<String> onPick) {
		super(Component.translatable("sayitenglish.mic.title"));
		this.previous = previous;
		this.onPick = onPick;
		this.chosen = current == null ? "" : current;
	}

	@Override
	protected void init() {
		devices.clear();
		devices.add(""); // system default first
		devices.addAll(Microphone.devices());
		int pages = Math.max(1, (devices.size() + PER_PAGE - 1) / PER_PAGE);
		page = Math.min(page, pages - 1);
		int x = this.width / 2 - 150;
		int y = this.height / 2 - 78;
		for (int i = 0; i < PER_PAGE; i++) {
			int idx = page * PER_PAGE + i;
			if (idx >= devices.size()) {
				break;
			}
			String d = devices.get(idx);
			this.addRenderableWidget(Button.builder(label(d), b -> pick(d)).bounds(x, y + i * 22, 300, 20).build());
		}
		int by = y + PER_PAGE * 22 + 30;
		if (pages > 1) {
			Button prev = Button.builder(Component.literal("<"), b -> {
				page--;
				rebuildWidgets();
			}).bounds(x, by, 40, 20).build();
			prev.active = page > 0;
			this.addRenderableWidget(prev);
			Button next = Button.builder(Component.literal(">"), b -> {
				page++;
				rebuildWidgets();
			}).bounds(x + 260, by, 40, 20).build();
			next.active = page < pages - 1;
			this.addRenderableWidget(next);
		}
		this.addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
				.bounds(x + 75, by, 150, 20).build());
		startTest();
	}

	private Component label(String device) {
		String name = device.isEmpty() ? I18n.get("sayitenglish.settings.mic.default") : device;
		if (name.length() > 40) {
			name = name.substring(0, 39) + "…";
		}
		return Component.literal(device.equals(chosen) ? "» " + name + " «" : name);
	}

	private void pick(String device) {
		chosen = device;
		Config c = Config.get();
		c.microphone = device;
		Config.save(c);
		onPick.accept(device);
		rebuildWidgets();
	}

	/** Opens the chosen microphone just to show its level — never while a challenge is listening. */
	private void startTest() {
		if (ChallengeSession.current != null) {
			return;
		}
		testing = Microphone.start(chosen, (pcm, n) -> {
		});
		testFailed = !testing;
	}

	@Override
	public void removed() {
		if (testing) {
			Microphone.stop();
			testing = false;
		}
		super.removed();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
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
		super.render(g, mouseX, mouseY, partialTick);
	*///?}
		int cx = this.width / 2;
		int x = cx - 150;
		int y = this.height / 2 - 78;
		ClientCompat.centered(g, this.font, this.title.getString(), cx, y - 30, 0xFFFFC94A);
		ClientCompat.centered(g, this.font, I18n.get("sayitenglish.mic.hint"), cx, y - 16, 0xFF9A9AAA);
		// level meter under the list
		int my = y + PER_PAGE * 22 + 6;
		String status = ChallengeSession.current != null ? I18n.get("sayitenglish.mic.busy")
				: testFailed ? I18n.get("sayitenglish.mic.failed") : I18n.get("sayitenglish.mic.speak");
		boolean silent = testing && Microphone.deadSilent;
		ClientCompat.text(g, this.font, status, x, my, testFailed ? 0xFFFF5A5A : 0xFFB8B8C8);
		if (silent) {
			// under the meter: the full reason, it does not fit next to it
			ClientCompat.centered(g, this.font, I18n.get(Microphone.silentKey()), cx, my + 14, 0xFFFF5A5A);
		}
		int bx = x + 130;
		ClientCompat.fill(g, bx, my + 1, x + 300, my + 8, 0xFF2C2E3E);
		float level = testing ? Microphone.level : 0;
		int w = (int) ((x + 300 - bx) * Math.min(1f, level * 2.5f));
		ClientCompat.fill(g, bx, my + 1, bx + w, my + 8, level > 0.04f ? 0xFF5BE37D : 0xFF6A6A7A);
	}
}
