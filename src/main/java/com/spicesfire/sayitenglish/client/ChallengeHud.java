package com.spicesfire.sayitenglish.client;

import com.spicesfire.sayitenglish.Config;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.resources.language.I18n;
//? if >=26.1 {
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} elif >=1.21 {
/*import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
*///?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}

/**
 * The challenge panel (top left): item icon, "SAY IT IN ENGLISH", the timer, the words, a time bar and
 * what the microphone heard with its score. After a challenge a banner shows the result for a moment.
 */
public final class ChallengeHud {
	private ChallengeHud() {
	}

	private static final int GOLD = 0xFFFFC94A, GREEN = 0xFF5BE37D, RED = 0xFFFF5A5A, GRAY = 0xFFB8B8C8,
			DIM = 0xFF8A8A9A, PANEL = 0xD0181A26, BAR_BG = 0xFF2C2E3E, READING = 0xFF8FD3FF, FOCUS = 0xFF6CF0FF, DIMMED = 0xFF4A4C5A;

	/** The trade screen covers the HUD: its question is drawn again on top of the screen. */
	//? if >=26.1 {
	public static void overScreen(net.minecraft.client.gui.screens.Screen screen, GuiGraphicsExtractor g) {
	//?} else {
	/*public static void overScreen(net.minecraft.client.gui.screens.Screen screen, GuiGraphics g) {
	*///?}
		Minecraft mc = Minecraft.getInstance();
		if (screen instanceof net.minecraft.client.gui.screens.inventory.MerchantScreen && mc.player != null
				&& ChallengeSession.current != null && ChallengeSession.prompt != null
				&& ChallengeSession.current.kind().equals("trade")) {
			panel(g, mc, mc.font);
		}
	}

	//? if >=26.1 {
	public static void render(GuiGraphicsExtractor g, DeltaTracker delta) {
	//?} elif >=1.21 {
	/*public static void render(GuiGraphics g, DeltaTracker delta) {
	*///?} else {
	/*public static void render(GuiGraphics g, float partialTick) {
	*///?}
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		Font font = mc.font;
		if (Config.get().paused && ChallengeSession.current == null) {
			// a small reminder in the corner: SayIt is paused, and which key starts it again
			String s = net.minecraft.client.resources.language.I18n.get("sayitenglish.hud.paused", SayItClient.pauseKeyName());
			ClientCompat.fill(g, 4, 4, 12 + font.width(s), 17, 0x90101018);
			ClientCompat.text(g, font, s, 8, 7, 0xFFB0B0BC);
		}
		if (ChallengeSession.current != null && ChallengeSession.prompt != null) {
			panel(g, mc, font);
		} else if (Config.get().teacherFree && Teacher.reacting()) {
			// on its own spot: it stays there for its reaction
			int[] t = HudLayout.free(Config.get(), mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
			Teacher.draw(g, t[0], t[1]);
		} else {
			Teacher.draw(g, -1, 0);
		}
		OthersHud.draw(g, mc, font);
		ChallengeSession.Banner b = ChallengeSession.banner;
		if (b != null) {
			long age = System.currentTimeMillis() - b.shownAt();
			if (age > 2800) {
				ChallengeSession.banner = null;
			} else {
				banner(g, mc, font, b);
			}
		}
	}

	//? if >=26.1 {
	private static void panel(GuiGraphicsExtractor g, Minecraft mc, Font font) {
	//?} else {
	/*private static void panel(GuiGraphics g, Minecraft mc, Font font) {
	*///?}
		var c = ChallengeSession.current;
		var p = ChallengeSession.prompt;
		boolean sentence = c.kind().equals("sentence");
		boolean sameLanguage = Words.gameIsTarget();
		float left = ChallengeSession.remaining();
		float frac = left / Math.max(1, ChallengeSession.secondsTotal());
		boolean recall = Config.get().mode.equals("recall") && !sameLanguage;
		boolean tries = ChallengeSession.triesMode();
		// no timer: the answer shows after the first wrong try instead of halfway
		// a word you master gives fewer hints: in "my language" mode its answer shows only near the end
		float revealAt = ChallengeSession.mastery(c.subject()) == 3 ? 0.25f : 0.5f;
		boolean reveal = !recall || (tries ? ChallengeSession.triesLeft() < Config.TRIES : frac < revealAt);

		String big = reveal ? p.target() : hint(p.target());
		String small = sameLanguage ? "" : p.nativeText();
		// how it is read, for scripts that are not Latin (pinyin / Russian in Latin letters); hidden with the word
		String reading = reveal ? Romanizer.of(p.target(), Words.learning().code()) : null;
		if (reading == null || Words.readingFaded(c.subject())) {
			reading = "";
		}
		float bigScale = sentence ? 1.0f : 1.5f;
		int screenW = mc.getWindow().getGuiScaledWidth();
		int textW = Math.max(Math.max((int) (ClientCompat.width(font, big) * bigScale), font.width(small)), font.width(reading));
		// "SAY IT IN GERMAN" / "ALMANCA SÖYLE": upper case in the game language's own rules
		String langName = I18n.get("sayitenglish.lang." + Words.learning().code());
		String label = I18n.get(sentence ? "sayitenglish.hud.say_sentence"
				: c.kind().equals("practice") ? "sayitenglish.hud.practice"
				: c.kind().equals("review") ? "sayitenglish.hud.review"
				: c.kind().equals("race") ? "sayitenglish.hud.race"
				: c.kind().equals("trade") ? "sayitenglish.hud.trade"
				: c.kind().equals("barter") ? "sayitenglish.hud.barter"
				: c.kind().equals("number") ? "sayitenglish.hud.say_number"
				: c.kind().equals("color") ? "sayitenglish.hud.say_color" : "sayitenglish.hud.say_word", langName)
				.toUpperCase(java.util.Locale.forLanguageTag(mc.getLanguageManager().getSelected().replace('_', '-')));
		// no timer: a heart for each try left instead of the seconds
		String secs = tries ? "❤".repeat(ChallengeSession.triesLeft()) + "♡".repeat(Config.TRIES - ChallengeSession.triesLeft())
				: (int) Math.ceil(left) + "s";
		// how to hear it: "[I] listen"
		String listen = I18n.get("sayitenglish.hud.listen", SayItClient.listenKeyName());
		int x = 8, y = 8;
		int w = Math.min(screenW - 16, Math.max(Math.max(200, textW + 44),
				30 + font.width(label) + 12 + font.width(listen) + 6 + font.width(secs) + 6));
		java.util.List<String> quiz = ChallengeSession.quiz;
		java.util.List<net.minecraft.world.item.ItemStack> pictures = ChallengeSession.quizItems;
		if (quiz != null && pictures != null) {
			// 1.3.8: a listening question: the word is only heard, the answers are pictures
			big = "♪ ?";
			small = I18n.get("sayitenglish.quiz.listen_again", SayItClient.listenKeyName());
			reading = "";
			label = I18n.get("sayitenglish.quiz.listen")
					.toUpperCase(java.util.Locale.forLanguageTag(mc.getLanguageManager().getSelected().replace('_', '-')));
			textW = Math.max(font.width(small), pictures.size() * 34);
			w = Math.min(screenW - 16, Math.max(w, textW + 44));
		} else if (quiz != null && ChallengeSession.quizReverse) {
			// 1.3.9: a reverse question: the learned word (and its reading) is shown, the answers are what it means
			big = p.target();
			small = "";
			reading = Words.readingFaded(c.subject()) ? "" : Words.reading(p.target());
			label = I18n.get("sayitenglish.quiz.reverse")
					.toUpperCase(java.util.Locale.forLanguageTag(mc.getLanguageManager().getSelected().replace('_', '-')));
			textW = Math.max((int) (ClientCompat.width(font, big) * bigScale), font.width(reading));
			for (String o : quiz) {
				textW = Math.max(textW, font.width("4. " + o));
			}
			w = Math.min(screenW - 16, Math.max(w, textW + 44));
		} else if (quiz != null) {
			// a multiple-choice question: the answer must not be shown, only what it means
			big = sameLanguage ? "?" : p.nativeText();
			small = "";
			reading = "";
			label = I18n.get("sayitenglish.quiz.which", langName)
					.toUpperCase(java.util.Locale.forLanguageTag(mc.getLanguageManager().getSelected().replace('_', '-')));
			for (String o : quiz) {
				textW = Math.max(textW, font.width("4. " + o));
			}
			w = Math.min(screenW - 16, Math.max(w, textW + 44));
		}
		// the header line ("WHICH ONE IS IT IN GERMAN" can be longer than "SAY IT IN GERMAN"): room for it all
		w = Math.min(screenW - 16, Math.max(w, 30 + font.width(label) + 12
				+ (reveal ? font.width(listen) + 6 : 0) + font.width(secs) + 6));
		boolean quizReadings = quiz != null && pictures == null && !ChallengeSession.quizReverse
				&& quiz.stream().anyMatch(o -> !Words.reading(o).isEmpty());
		int h = 50 + (small.isEmpty() ? 0 : 10) + (reading.isEmpty() ? 0 : 11)
				+ (quiz == null ? 0 : pictures != null ? 20 : quiz.size() * (quizReadings ? 20 : 10));
		// where the player wants it (Settings › Panel: a preset, or dragged anywhere)
		int screenH = mc.getWindow().getGuiScaledHeight();
		int[] spot = HudLayout.panel(Config.get(), screenW, screenH, w, h);
		x = spot[0];
		y = spot[1];

		ClientCompat.fill(g, x, y, x + w, y + h, PANEL);
		ClientCompat.fill(g, x, y, x + 2, y + h, GOLD);
		if (!p.icon().isEmpty() && pictures == null && !(quiz != null && ChallengeSession.quizReverse)) {
			ClientCompat.item(g, p.icon(), x + 8, y + 14);
		}
		int tx = x + 30;
		ClientCompat.text(g, font, label, tx, y + 5, DIM);
		ClientCompat.text(g, font, secs, x + w - 6 - font.width(secs), y + 5, tries || left < 4 ? RED : GRAY);
		int listenX = x + w - 12 - font.width(secs) - font.width(listen);
		// on a narrow screen the listen hint is left out rather than drawn over the header
		if (reveal && listenX > tx + font.width(label) + 6) {
			ClientCompat.text(g, font, listen, listenX, y + 5, DIM);
		}

		ClientCompat.push(g, tx, y + 16, bigScale);
		boolean[] missed = reveal && !ChallengeSession.heard.isEmpty() && ChallengeSession.best < c.passScore()
				? missed(big, ChallengeSession.bestHeard, Words.learning().code()) : null;
		String focus = Config.get().highlight && quiz == null ? p.focus() : "";
		int at = focus.isEmpty() ? -1 : big.indexOf(focus);
		if (ClientCompat.rightToLeft(big)) {
			// joined right-to-left letters cannot be coloured one by one, so the whole word is drawn
			ClientCompat.text(g, font, big, 0, 0, GOLD);
		} else if (missed == null && at >= 0) {
			// the word that names the thing stands out in the sentence
			ClientCompat.text(g, font, big.substring(0, at), 0, 0, GOLD);
			ClientCompat.text(g, font, focus, font.width(big.substring(0, at)), 0, FOCUS);
			ClientCompat.text(g, font, big.substring(at + focus.length()), font.width(big.substring(0, at + focus.length())), 0, GOLD);
		} else if (missed == null) {
			ClientCompat.text(g, font, big, 0, 0, GOLD);
		} else {
			// the letters that were not heard turn red, so the player sees which part to say better
			for (int i = 0; i < big.length(); ) {
				int end = big.offsetByCodePoints(i, 1);
				ClientCompat.text(g, font, big.substring(i, end), font.width(big.substring(0, i)), 0, missed[i] ? RED : GOLD);
				i = end;
			}
		}
		ClientCompat.pop(g);
		int line = y + 16 + (int) (10 * bigScale) + 2;
		if (!reading.isEmpty()) {
			ClientCompat.text(g, font, reading, tx, line, READING);
			line += 11;
		}
		if (!small.isEmpty()) {
			ClientCompat.text(g, font, small, tx, line, GRAY);
			line += 11;
		}
		if (quiz != null && pictures != null) {
			for (int i = 0; i < pictures.size(); i++) {
				ClientCompat.text(g, font, (i + 1) + ".", tx + i * 34, line + 5, i == ChallengeSession.quizDimmed ? DIMMED : 0xFFFFFFFF);
				ClientCompat.item(g, pictures.get(i), tx + i * 34 + 12, line);
			}
			line += 20;
		} else if (quiz != null) {
			for (int i = 0; i < quiz.size(); i++) {
				// 1.3.9: the wrong answer taken away at half time is greyed out
				boolean gone = i == ChallengeSession.quizDimmed;
				ClientCompat.text(g, font, (i + 1) + ". " + (gone ? "—" : quiz.get(i)), tx, line, gone ? DIMMED : 0xFFFFFFFF);
				line += 10;
				if (quizReadings) {
					// how the answer is read: furigana / pinyin / Latin letters, under it
					ClientCompat.text(g, font, "   " + Words.reading(quiz.get(i)), tx, line, READING);
					line += 10;
				}
			}
		}
		// time bar
		ClientCompat.fill(g, tx, line, x + w - 6, line + 2, BAR_BG);
		float bar = tries ? ChallengeSession.triesLeft() / (float) Config.TRIES : frac;
		ClientCompat.fill(g, tx, line, tx + (int) ((x + w - 6 - tx) * bar), line + 2, (tries ? bar < 0.5f : left < 4) ? RED : GOLD);
		line += 5;
		// what was heard
		String status;
		int color = DIM;
		SpeechEngine e = SpeechEngine.forConfig(Config.get().engine, ChallengeSession.language);
		if (quiz != null) {
			status = I18n.get("sayitenglish.quiz.hint", SayItClient.answerKeysName(), SayItClient.typeKeyName());
		} else if (!ChallengeSession.heard.isEmpty()) {
			int best = ChallengeSession.best;
			status = I18n.get("sayitenglish.hud.heard", ChallengeSession.bestHeard, best);
			color = best >= c.passScore() ? GREEN : RED;
		} else if (!e.ready()) {
			// 1.3.5: "no speech model yet" already says how to type: the typing hint is not added twice
			status = e.statusKey().equals("sayitenglish.hud.model_ask") ? I18n.get(e.statusKey()) : I18n.get(e.statusKey(), e.statusArg()) + "  " + I18n.get("sayitenglish.hud.type_hint",
					SayItClient.typeKeyName());
		} else if (ChallengeSession.micTried && !ChallengeSession.micOk) {
			status = I18n.get("sayitenglish.hud.no_mic", SayItClient.typeKeyName());
		} else if (Microphone.deadSilent) {
			// short here; the microphone screen (U) gives the full reason
			status = I18n.get("sayitenglish.hud.mic_silent", SayItClient.settingsKeyName());
			color = RED;
		} else {
			status = I18n.get("sayitenglish.hud.listening");
		}
		ClientCompat.text(g, font, status, tx, line, color);
		// microphone level
		if (ChallengeSession.micOk) {
			int mh = (int) (Microphone.level * (h - 8));
			ClientCompat.fill(g, x + w - 4, y + h - 4 - mh, x + w - 2, y + h - 4, GREEN);
		}
		int[] t = HudLayout.teacher(Config.get(), screenW, screenH, x, y, w);
		Teacher.draw(g, t[0], t[1]);
	}

	//? if >=26.1 {
	private static void banner(GuiGraphicsExtractor g, Minecraft mc, Font font, ChallengeSession.Banner b) {
	//?} else {
	/*private static void banner(GuiGraphics g, Minecraft mc, Font font, ChallengeSession.Banner b) {
	*///?}
		int cx = mc.getWindow().getGuiScaledWidth() / 2;
		int y = mc.getWindow().getGuiScaledHeight() / 4;
		String head;
		if (b.success()) {
			head = I18n.get(b.kind().equals("word") || b.kind().equals("block") ? "sayitenglish.hud.unlocked"
					: b.kind().equals("sentence") ? "sayitenglish.hud.phrase" : "sayitenglish.hud.correct");
		} else {
			// the penalty set here is the server's own only in single player; on a server it may differ
			boolean local = mc.hasSingleplayerServer();
			head = I18n.get(b.kind().equals("word") && local ? "sayitenglish.hud.lost." + Config.get().penalty
					: b.kind().equals("mob") && local && java.util.List.of("delete", "drop", "wipe").contains(Config.get().penalty)
					? "sayitenglish.hud.fled" : "sayitenglish.hud.missed");
		}
		int color = b.success() ? GREEN : RED;
		ClientCompat.push(g, cx, y, 2.0f);
		ClientCompat.centered(g, font, head, 0, 0, color);
		ClientCompat.pop(g);
		ClientCompat.centered(g, font, b.text(), cx, y + 22, GOLD);
		ClientCompat.centered(g, font, I18n.get(b.success() ? "sayitenglish.hud.score" : "sayitenglish.hud.best_try", b.score()),
				cx, y + 34, GRAY);
		if (b.success() && b.spoken()) {
			// 1.3.0: how close the pronunciation came to the word's native form, in words
			ClientCompat.centered(g, font, I18n.get("sayitenglish.hud.accent", I18n.get("sayitenglish.accent." + accent(b.score()))),
					cx, y + 46, b.score() >= 88 ? GREEN : GRAY);
		}
	}

	/** Accent tier of a passing score. */
	static String accent(int score) {
		return score >= 95 ? "native" : score >= 88 ? "great" : score >= 80 ? "good" : "clear";
	}

	private static String missedKey = "";
	private static boolean[] missedCache;

	/**
	 * Which characters of the target were not heard (indexed by char position; spaces and punctuation never
	 * count). The longest common subsequence of the two, compared without case or accents ("é" ≈ "e"). Null for
	 * Chinese and Japanese: the recognizer may write another character that sounds the same, so a red mark
	 * there would mislead.
	 */
	static boolean[] missed(String target, String heard, String language) {
		if (com.spicesfire.sayitenglish.Languages.chinese(language) || "ja".equals(language) || heard.isEmpty()) {
			return null;
		}
		String key = target + '\n' + heard;
		if (!key.equals(missedKey)) {
			String t = fold(target), h = fold(heard);
			int n = t.length(), m = h.length();
			int[][] lcs = new int[n + 1][m + 1];
			for (int i = n - 1; i >= 0; i--) {
				for (int j = m - 1; j >= 0; j--) {
					lcs[i][j] = t.charAt(i) == h.charAt(j) ? lcs[i + 1][j + 1] + 1 : Math.max(lcs[i + 1][j], lcs[i][j + 1]);
				}
			}
			boolean[] out = new boolean[target.length()];
			int i = 0, j = 0;
			while (i < n) {
				if (j < m && t.charAt(i) == h.charAt(j)) {
					i++;
					j++;
				} else if (j < m && lcs[i][j + 1] >= lcs[i + 1][j]) {
					j++;
				} else {
					out[i] = Character.isLetterOrDigit(target.charAt(i));
					i++;
				}
			}
			missedKey = key;
			missedCache = out;
		}
		return missedCache;
	}

	/** Lower case, accents off, one char per char of the input (so positions still match the target). */
	private static String fold(String s) {
		StringBuilder b = new StringBuilder(s.length());
		for (int k = 0; k < s.length(); k++) {
			String c = java.text.Normalizer.normalize(String.valueOf(s.charAt(k)), java.text.Normalizer.Form.NFD)
					.replaceAll("\\p{M}", "");
			b.append(c.isEmpty() ? s.charAt(k) : Character.toLowerCase(c.charAt(0)));
		}
		return b.toString();
	}

	/** "Wooden Pickaxe" → "W_____ P______": first letters as a hint in recall mode. */
	static String hint(String s) {
		StringBuilder b = new StringBuilder();
		boolean first = true;
		for (char ch : s.toCharArray()) {
			if (Character.isLetter(ch)) {
				b.append(first ? ch : '_');
				first = false;
			} else {
				b.append(ch);
				first = true;
			}
		}
		return b.toString();
	}
}
