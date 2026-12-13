package com.spicesfire.sayitenglish.client;

import java.util.List;

import net.minecraft.client.gui.components.Button;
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
 * A multiple-choice question: "Which one means: wooden axe?" and four answers in the learned language. Click one
 * or press 1-4. The timer keeps running; Esc closes the screen and the type key opens it again.
 */
public class QuizScreen extends Screen {
	public QuizScreen() {
		super(Component.translatable("sayitenglish.quiz.title"));
	}

	@Override
	protected void init() {
		List<String> options = ChallengeSession.quiz;
		if (options == null) {
			return;
		}
		int w = Math.min(380, this.width - 20);
		int x = this.width / 2 - w / 2;
		int y = this.height / 2 - 4;
		int bw = (w - 6) / 2;
		int pitch = pitch(options);
		buttons.clear();
		for (int i = 0; i < options.size(); i++) {
			int index = i;
			// 1.3.8: a listening question shows only the number; the picture is drawn on the button
			String label = ChallengeSession.quizItems != null ? (i + 1) + "." : (i + 1) + ". " + options.get(i);
			buttons.add(this.addRenderableWidget(Button.builder(Component.literal(fit(label, bw - 8)), b -> pick(index))
					.bounds(x + (i % 2) * (bw + 6), y + (i / 2) * pitch, bw, 20).build()));
		}
	}

	private final java.util.List<Button> buttons = new java.util.ArrayList<>();

	/** Rows are further apart when the answers come with a reading (furigana, pinyin…) under each button. */
	private int pitch(List<String> options) {
		return ChallengeSession.quizItems == null && !ChallengeSession.quizReverse
				&& options.stream().anyMatch(o -> !Words.reading(o).isEmpty()) ? 36 : 24;
	}

	/** Long sentences are shortened to the button; the whole text is in the question above anyway. */
	private String fit(String s, int width) {
		if (this.font.width(s) <= width) {
			return s;
		}
		while (s.length() > 4 && this.font.width(s + "…") > width) {
			s = s.substring(0, s.length() - 1);
		}
		return s + "…";
	}

	private void pick(int index) {
		ChallengeSession.answer(index);
		onClose();
	}

	@Override
	//? if >=1.21.9 {
	public boolean keyPressed(KeyEvent e) {
		int key = e.key();
	//?} else {
	/*public boolean keyPressed(int key, int scan, int mods) {
	*///?}
		// 1-4 on the number row or the keypad (26.3 renumbered the keys: only the names are safe)
		int row = key - com.mojang.blaze3d.platform.InputConstants.KEY_1, pad = key - com.mojang.blaze3d.platform.InputConstants.KEY_NUMPAD1;
		int index = row >= 0 && row < 4 ? row : pad >= 0 && pad < 4 ? pad : -1;
		if (index >= 0 && ChallengeSession.quiz != null && index < ChallengeSession.quiz.size() && index != ChallengeSession.quizDimmed) {
			pick(index);
			return true;
		}
		//? if >=1.21.9 {
		return super.keyPressed(e);
		//?} else {
		/*return super.keyPressed(key, scan, mods);
		*///?}
	}

	@Override
	public void tick() {
		if (ChallengeSession.current == null || ChallengeSession.quiz == null) {
			onClose();
			return;
		}
		// 1.3.9: the wrong answer taken away at half time cannot be picked any more
		int gone = ChallengeSession.quizDimmed;
		if (gone >= 0 && gone < buttons.size()) {
			buttons.get(gone).active = false;
		}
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
		var p = ChallengeSession.prompt;
		if (p == null) {
			return;
		}
		int cx = this.width / 2, y = this.height / 2 - 4;
		List<net.minecraft.world.item.ItemStack> pictures = ChallengeSession.quizItems;
		boolean reverse = ChallengeSession.quizReverse;
		if (!p.icon().isEmpty() && pictures == null && !reverse) {
			ClientCompat.item(g, p.icon(), cx - 8, y - 62);
		}
		String lang = I18n.get("sayitenglish.lang." + Words.learning().code());
		ClientCompat.centered(g, this.font, pictures != null ? I18n.get("sayitenglish.quiz.listen")
				: reverse ? I18n.get("sayitenglish.quiz.reverse") : I18n.get("sayitenglish.quiz.which", lang), cx, y - 42, 0xFF8A8A9A);
		String ask = pictures != null ? I18n.get("sayitenglish.quiz.listen_again", SayItClient.listenKeyName())
				: reverse ? p.target() : Words.gameIsTarget() ? "" : p.nativeText();
		ClientCompat.centered(g, this.font, ask, cx, y - 30, 0xFFFFC94A);
		if (reverse && !Words.readingFaded(ChallengeSession.current.subject())) {
			// 1.3.9: the learned word's reading (furigana, pinyin…) above it
			ClientCompat.centered(g, this.font, Words.reading(p.target()), cx, y - 54, 0xFF8FD3FF);
		}
		float left = ChallengeSession.remaining();
		ClientCompat.centered(g, this.font, (int) Math.ceil(left) + "s", cx, y - 16, left < 4 ? 0xFFFF5A5A : 0xFFB8B8C8);
		List<String> options = ChallengeSession.quiz;
		int rows = 1;
		if (options != null) {
			int w = Math.min(380, this.width - 20);
			int x = this.width / 2 - w / 2;
			int bw = (w - 6) / 2;
			int pitch = pitch(options);
			rows = (options.size() + 1) / 2;
			for (int i = 0; i < options.size(); i++) {
				if (pictures != null && i < pictures.size()) {
					ClientCompat.item(g, pictures.get(i), x + (i % 2) * (bw + 6) + bw / 2 + 10, y + (i / 2) * pitch + 2);
					continue;
				}
				String reading = reverse ? "" : Words.reading(options.get(i));
				if (!reading.isEmpty()) {
					int cxb = x + (i % 2) * (bw + 6) + bw / 2;
					ClientCompat.centered(g, this.font, fit(reading, bw - 6), cxb, y + (i / 2) * pitch + 23, 0xFF8FD3FF);
				}
			}
			ClientCompat.centered(g, this.font, I18n.get("sayitenglish.quiz.keys"), cx, y + (rows - 1) * pitch + 46, 0xFF8A8A9A);
			return;
		}
		ClientCompat.centered(g, this.font, I18n.get("sayitenglish.quiz.keys"), cx, y + 52, 0xFF8A8A9A);
	}
}
