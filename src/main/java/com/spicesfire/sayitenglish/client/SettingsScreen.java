package com.spicesfire.sayitenglish.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import com.spicesfire.sayitenglish.Config;
import com.spicesfire.sayitenglish.Languages;
import com.spicesfire.sayitenglish.Packets;
import com.spicesfire.sayitenglish.platform.ClientPlatform;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
//? if >=26.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor;
//?} else {
/*import net.minecraft.client.gui.GuiGraphics;
*///?}

/**
 * All of SayIt's settings on one screen with four tabs: language and voice, questions, display and advanced.
 * Pointing at a setting (or picking it with Tab) explains it in the box below; server rules carry a flag (on a
 * server only operators can change them). Every change is kept right away; the server rules are sent when the
 * screen closes.
 */
public class SettingsScreen extends Screen {
	private static final int[] PASS_SCORES = {60, 70, 75, 80, 85, 90};
	private static final String[] TABS = {"voice", "questions", "display", "advanced"};
	/** The tab shown last time (kept while the game runs). */
	private static String lastTab = "voice";

	private final Screen previous;
	private String tab = lastTab;
	/** Each button's explanation key, and whether it is a server rule. */
	private final Map<AbstractWidget, String> descriptions = new HashMap<>();
	private final java.util.Set<AbstractWidget> serverRules = new java.util.HashSet<>();
	/** Values when the screen opened: what changed is sent to the server on closing. */
	private final String penalty0, extra0, repeat0, engine0, unlock0;
	private final int time0, strikes0, look0, level0, pass0;
	private final boolean rewards0, reviews0, crown0, trades0, lock0;
	private int level = ChallengeSession.level;

	public SettingsScreen(Screen previous) {
		super(Component.translatable("sayitenglish.settings.title"));
		this.previous = previous;
		Config c = Config.get();
		penalty0 = c.penalty;
		extra0 = c.extraPenalty;
		repeat0 = c.repeat;
		engine0 = c.engine;
		unlock0 = c.unlock;
		time0 = c.wordSeconds;
		strikes0 = c.strikes;
		look0 = c.lookChance;
		rewards0 = c.rewards;
		reviews0 = c.reviews;
		crown0 = c.wearCrown;
		trades0 = c.trades;
		lock0 = c.creatureLock;
		level0 = ChallengeSession.level;
		pass0 = c.passScore;
	}

	private int top() {
		return Math.max(4, this.height / 2 - 118);
	}

	// ------------------------------------------------------------------ building the tab

	/** A setting: its label (worked out again after each click), what a click does, its explanation. */
	private record Opt(Supplier<Component> label, Runnable click, String desc, boolean server, boolean wide) {
	}

	@Override
	protected void init() {
		descriptions.clear();
		serverRules.clear();
		int x = this.width / 2 - 150;
		int top = top();
		// tabs: the open one is greyed out
		int tw = (300 - 3 * 4) / 4;
		for (int i = 0; i < TABS.length; i++) {
			String t = TABS[i];
			Button b = Button.builder(Component.translatable("sayitenglish.menu.tab." + t), btn -> {
				tab = t;
				lastTab = t;
				rebuild();
			}).bounds(x + i * (tw + 4), top + 14, tw, 20).build();
			b.active = !t.equals(tab);
			this.addRenderableWidget(b);
		}

		Config c = Config.get();
		List<Opt> opts = new ArrayList<>();
		int y = top + 42;
		switch (tab) {
			case "voice" -> {
				opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.learning", Languages.of(ChallengeSession.language).selfName()),
						() -> ClientCompat.openScreen(this.minecraft, new LanguageScreen(this)), "learning", false, true));
				// 1.3.5: every language's speech model: size, installed or not, Install / Remove
				opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.models"),
						() -> ClientCompat.openScreen(this.minecraft, new LanguageManagerScreen(this, 0)), "models", false, true));
				List<String> regions = Languages.DIALECTS.get(ChallengeSession.language);
				if (regions != null) {
					// 1.3.0: Spain / Latin America, France / Québec, Brazil / Portugal
					opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.dialect",
							Languages.dialectName(c.dialects.getOrDefault(ChallengeSession.language, regions.get(0)))),
							() -> {
								String now = c.dialects.getOrDefault(ChallengeSession.language, regions.get(0));
								c.dialects.put(ChallengeSession.language, regions.get((regions.indexOf(now) + 1) % regions.size()));
							}, "dialect", false, true));
				}
				opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.engine", Component.translatable("sayitenglish.engine." + c.engine)),
						() -> {
							c.engine = next(Config.ENGINES, c.engine);
							save();
							rebuild(); // the Groq key box comes and goes
						}, "engine", false, true));
				y = place(opts, x, y);
				opts.clear();
				if (c.engine.equals("groq")) {
					EditBox key = new EditBox(this.font, x, y, 300, 20, Component.translatable("sayitenglish.settings.key"));
					key.setMaxLength(200);
					key.setHint(Component.translatable("sayitenglish.settings.key"));
					key.setValue(c.groqKey);
					key.setResponder(v -> c.groqKey = v.trim());
					this.addRenderableWidget(key);
					descriptions.put(key, "key");
					y += 24;
				}
				opts.add(new Opt(this::micLabel, () -> ClientCompat.openScreen(this.minecraft,
						new MicrophoneScreen(this, c.microphone, d -> {
							c.microphone = d;
							save();
						})), "mic", false, true));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.voice",
						Component.translatable("sayitenglish.voice.engine." + c.ttsEngine).copy().append(" · ")
								.append(Component.translatable("sayitenglish.voice.type." + c.voiceType))),
						() -> ClientCompat.openScreen(this.minecraft, new VoiceScreen(this)), "voice", false, true));
			}
			case "questions" -> {
				// 1.3.0: one click sets penalty, extra penalty, hard mode, answer time and pass score together
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.difficulty",
						Component.translatable("sayitenglish.difficulty." + c.preset())), () -> {
							int i = -1;
							for (int k = 0; k < Config.PRESETS.size(); k++) {
								if (Config.PRESETS.get(k).name().equals(c.preset())) {
									i = k;
								}
							}
							Config.PRESETS.get((i + 1) % Config.PRESETS.size()).apply(c);
							save();
							rebuild(); // the rules below show the new values
						}, "difficulty", true, true));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.level", Component.translatable("sayitenglish.rules.level_" + level)),
						() -> level = (level + 1) % 3, "level", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.paused",
						Component.translatable(c.paused ? "sayitenglish.settings.paused_yes" : "sayitenglish.settings.paused_no")),
						() -> SayItClient.setPaused(!c.paused), "paused", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.mode", Component.translatable("sayitenglish.mode." + c.mode)),
						() -> c.mode = next(Config.MODES, c.mode), "mode", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.time", c.wordSeconds == 0
						? Component.translatable("sayitenglish.rules.seconds_none", Config.TRIES)
						: Component.translatable("sayitenglish.rules.seconds", c.wordSeconds)), () -> {
							c.wordSeconds = next(Config.ANSWER_SECONDS, c.wordSeconds);
							c.sentenceSeconds = c.wordSeconds == 0 ? 0 : Math.max(5, Math.min(90, Math.round(c.wordSeconds * 4 / 3f)));
						}, "time", true, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.penalty", Component.translatable("sayitenglish.penalty." + c.penalty)),
						() -> c.penalty = nextPenalty(Config.PENALTIES, c.penalty), "penalty", true, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.extra", c.extraPenalty.equals("none")
						? CommonComponents.OPTION_OFF : Component.translatable("sayitenglish.penalty." + c.extraPenalty)),
						() -> c.extraPenalty = nextPenalty(Config.EXTRA_PENALTIES, c.extraPenalty), "extra", true, false));
				opts.add(new Opt(() -> c.strikes == 0 ? Component.translatable("sayitenglish.rules.strikes", CommonComponents.OPTION_OFF)
						: Component.translatable("sayitenglish.rules.strikes", Component.translatable("sayitenglish.rules.strikes_n", c.strikes)),
						() -> c.strikes = next(Config.STRIKES, c.strikes), "strikes", true, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.rewards", onOff(c.rewards)),
						() -> c.rewards = !c.rewards, "rewards", true, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.reviews", onOff(c.reviews)),
						() -> c.reviews = !c.reviews, "reviews", true, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.repeat", Component.translatable("sayitenglish.rules.repeat_" + c.repeat)),
						() -> c.repeat = c.repeat.equals("often") ? "normal" : "often", "repeat", true, false));
				opts.add(new Opt(() -> c.lookChance == 0 ? Component.translatable("sayitenglish.rules.look", CommonComponents.OPTION_OFF)
						: Component.translatable("sayitenglish.rules.look", Component.translatable("sayitenglish.rules.look_n", c.lookChance)),
						() -> c.lookChance = next(Config.LOOK_CHANCES, c.lookChance), "look", true, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.quiz", Component.translatable("sayitenglish.rules.quiz_" + c.quiz)),
						() -> c.quiz = next(Config.QUIZ, c.quiz), "quiz", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.listen_quiz", onOff(c.listenQuiz)),
						() -> c.listenQuiz = !c.listenQuiz, "listen_quiz", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.reverse_quiz", onOff(c.reverseQuiz)),
						() -> c.reverseQuiz = !c.reverseQuiz, "reverse_quiz", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.quiz_hints", onOff(c.quizHints)),
						() -> c.quizHints = !c.quizHints, "quiz_hints", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.bed_quiz", onOff(c.bedQuiz)),
						() -> c.bedQuiz = !c.bedQuiz, "bed_quiz", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.random", onOff(c.randomLanguage)),
						() -> c.randomLanguage = !c.randomLanguage, "random", false, false));
			}
			case "display" -> {
				opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.panel", Component.translatable("sayitenglish.panel." + c.hudPosition)),
						() -> ClientCompat.openScreen(this.minecraft, new LayoutScreen(this)), "panel", false, true));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.teacher", onOff(c.teacher)),
						() -> c.teacher = !c.teacher, "teacher", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.teacher_talk",
						Component.translatable("sayitenglish.rules.teacher_talk_" + c.teacherTalk)),
						() -> c.teacherTalk = (c.teacherTalk + 1) % 3, "teacher_talk", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.teacher_topics"),
						() -> ClientCompat.openScreen(this.minecraft, new TeacherTopicsScreen(this)), "teacher_topics", false, true));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.immersion", onOff(c.immersion)),
						() -> c.immersion = !c.immersion, "immersion", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.menu_theme", Component.translatable("sayitenglish.theme." + c.menuTheme)),
						() -> c.menuTheme = next(UiTheme.THEMES, c.menuTheme), "menu_theme", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.show_others", onOff(c.showOthers)),
						() -> c.showOthers = !c.showOthers, "show_others", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.holidays", onOff(c.holidays)),
						() -> c.holidays = !c.holidays, "holidays", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.highlight", onOff(c.highlight)),
						() -> c.highlight = !c.highlight, "highlight", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.tips", onOff(c.joinTips)),
						() -> c.joinTips = !c.joinTips, "tips", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.crown", onOff(c.wearCrown)),
						() -> c.wearCrown = !c.wearCrown, "crown", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.input",
						Component.translatable(c.quizMouse ? "sayitenglish.rules.input_mouse" : "sayitenglish.rules.input_keys")),
						() -> c.quizMouse = !c.quizMouse, "input", false, false));
				if ("ja".equals(ChallengeSession.language)) {
					opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.ja_reading",
							Component.translatable("sayitenglish.ja_reading." + c.japaneseReading)),
							() -> c.japaneseReading = next(Config.JAPANESE_READINGS, c.japaneseReading), "ja_reading", false, false));
					opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.ja_kanji_only", onOff(c.furiganaKanjiOnly)),
							() -> c.furiganaKanjiOnly = !c.furiganaKanjiOnly, "ja_kanji_only", false, false));
					opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.ja_spaces", onOff(c.japaneseSpaces)),
							() -> c.japaneseSpaces = !c.japaneseSpaces, "ja_spaces", false, false));
					opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.fade_readings", onOff(c.fadeReadings)),
							() -> c.fadeReadings = !c.fadeReadings, "fade_readings", false, false));
				} else if ("zh-TW".equals(ChallengeSession.language)) {
					opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.readings", onOff(c.readings)),
							() -> c.readings = !c.readings, "readings", false, false));
					opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.zh_reading",
							Component.translatable("sayitenglish.zh_reading." + c.chineseReading)),
							() -> c.chineseReading = c.chineseReading.equals("zhuyin") ? "pinyin" : "zhuyin", "zh_reading", false, false));
					opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.fade_readings", onOff(c.fadeReadings)),
							() -> c.fadeReadings = !c.fadeReadings, "fade_readings", false, false));
				} else if (List.of("zh", "ko", "ru", "uk", "el", "en", "ar", "yue").contains(ChallengeSession.language)) {
					opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.readings", onOff(c.readings)),
							() -> c.readings = !c.readings, "readings", false, false));
					opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.fade_readings", onOff(c.fadeReadings)),
							() -> c.fadeReadings = !c.fadeReadings, "fade_readings", false, false));
					if (List.of("ru", "uk", "el", "ko", "en", "ar", "yue").contains(ChallengeSession.language)) {
						opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.reading_letters",
								Component.translatable("sayitenglish.reading_letters." + c.readingLetters)),
								() -> c.readingLetters = c.readingLetters.equals("own") ? "standard" : "own", "reading_letters", false, false));
					}
				}
			}
			default -> { // advanced
				opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.pass", c.passScore),
						() -> c.passScore = next(PASS_SCORES, c.passScore), "pass", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.sentences", onOff(c.sentences)),
						() -> c.sentences = !c.sentences, "sentences", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.actions", onOff(c.actions)),
						() -> c.actions = !c.actions, "actions", false, false));
				// 1.3.1: when an item counts as known (server rule), and how often an exam comes
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.unlock", Component.translatable("sayitenglish.unlock." + c.unlock)),
						() -> c.unlock = next(Config.UNLOCKS, c.unlock), "unlock", true, false));
				opts.add(new Opt(() -> c.examMinutes == 0 ? Component.translatable("sayitenglish.rules.exam", CommonComponents.OPTION_OFF)
						: Component.translatable("sayitenglish.rules.exam", Component.translatable("sayitenglish.rules.exam_n", c.examMinutes)),
						() -> c.examMinutes = next(Config.EXAM_MINUTES, c.examMinutes), "exam", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.trades", onOff(c.trades)),
						() -> c.trades = !c.trades, "trades", true, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.creature_lock", onOff(c.creatureLock)),
						() -> c.creatureLock = !c.creatureLock, "creature_lock", true, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.save_progress"),
						ProgressFiles::save, "save_progress", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.settings.load_progress"),
						ProgressFiles::load, "load_progress", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.rules.update_notice", onOff(c.updateNotice)),
						() -> c.updateNotice = !c.updateNotice, "update_notice", false, false));
				opts.add(new Opt(() -> Component.translatable("sayitenglish.guide.title"),
						() -> ClientCompat.openScreen(this.minecraft, new GuideScreen(this)), "guide", false, false));
				// 1.3.2: the log to mclo.gs and the link to the clipboard, for a bug report
				if (this.minecraft.player != null) {
					opts.add(new Opt(() -> Component.translatable("sayitenglish.report.button"), ReportProblem::upload, "report", false, false));
				}
			}
		}
		place(opts, x, y);

		this.addRenderableWidget(Button.builder(Component.translatable("sayitenglish.menu.done"), b -> onClose())
				.bounds(this.width / 2 - 75, top + 226, 150, 20).build());
	}

	/** Lays the settings out in two columns (wide ones take a whole row); returns the next free row. */
	private int place(List<Opt> opts, int x, int y) {
		int col = 0;
		for (Opt o : opts) {
			if (o.wide() && col == 1) {
				col = 0;
				y += 24;
			}
			int w = o.wide() ? 300 : 148;
			int bx = x + (o.wide() ? 0 : col * 152);
			Button b = Button.builder(label(o), btn -> {
				o.click().run();
				save();
				btn.setMessage(label(o));
			}).bounds(bx, y, w, 20).build();
			this.addRenderableWidget(b);
			descriptions.put(b, o.desc());
			if (o.server()) {
				serverRules.add(b);
			}
			if (o.wide() || col == 1) {
				col = 0;
				y += 24;
			} else {
				col = 1;
			}
		}
		return col == 1 ? y + 24 : y;
	}

	/** Server rules start with a gold flag. */
	private Component label(Opt o) {
		Component l = o.label().get();
		return o.server() ? Component.literal("⚑ ").withStyle(ChatFormatting.GOLD).append(l) : l;
	}

	private void rebuild() {
		this.clearWidgets();
		this.init();
	}

	private static void save() {
		Config.save(Config.get());
	}

	/**
	 * The next penalty, leaving out "mobs" on a server older than 1.3.2: it would turn down the whole rules packet,
	 * and every other change made with it too.
	 */
	private String nextPenalty(String[] options, String current) {
		String n = next(options, current);
		boolean old = this.minecraft.getConnection() != null && !ChallengeSession.server132;
		return old && n.equals("mobs") ? next(options, n) : n;
	}

	private static String next(String[] options, String current) {
		int i = Arrays.asList(options).indexOf(current);
		return options[(i + 1) % options.length];
	}

	private static int next(int[] options, int current) {
		for (int i = 0; i < options.length; i++) {
			if (options[i] == current) {
				return options[(i + 1) % options.length];
			}
		}
		return options[0];
	}

	private static Component onOff(boolean b) {
		return b ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF;
	}

	private Component micLabel() {
		String m = Config.get().microphone;
		Component name = m.isEmpty() ? Component.translatable("sayitenglish.settings.mic.default")
				: Component.literal(m.length() > 34 ? m.substring(0, 33) + "…" : m);
		return Component.translatable("sayitenglish.settings.mic", name);
	}

	// ------------------------------------------------------------------ closing

	@Override
	public void onClose() {
		Config c = Config.get();
		Config.save(c);
		if (this.minecraft.getConnection() != null) {
			SayItClient.sendFeatures();
			if (!c.penalty.equals(penalty0) || c.rewards != rewards0 || c.strikes != strikes0) {
				ClientPlatform.I.sendToServer(new Packets.SetPenalty(c.penalty, c.rewards, c.strikes));
			}
			if ((c.wordSeconds != time0 || !c.extraPenalty.equals(extra0) || !c.repeat.equals(repeat0) || c.lookChance != look0
					|| c.reviews != reviews0 || c.trades != trades0 || c.creatureLock != lock0)
					&& ClientPlatform.I.serverHasChannel(Packets.SetRules.TYPE)) {
				ClientPlatform.I.sendToServer(new Packets.SetRules(c.wordSeconds, c.extraPenalty, c.repeat, c.lookChance, c.reviews,
						c.trades, c.creatureLock));
			}
			if (!c.unlock.equals(unlock0)) {
				ClientPlatform.I.sendToServer(new Packets.Result(Packets.UNLOCK_ID,
						java.util.Arrays.asList(Config.UNLOCKS).indexOf(c.unlock), "unlock"));
			}
			if (c.passScore != pass0) {
				// the server puts its own pass score into every challenge: an operator's choice goes there too
				ClientPlatform.I.sendToServer(new Packets.Result(Packets.PASS_SCORE_ID, c.passScore, "pass"));
			}
			if (level != level0) {
				ClientPlatform.I.sendToServer(new Packets.SetCrown(c.wearCrown, level));
				ChallengeSession.level = level;
			} else if (c.wearCrown != crown0) {
				SayItClient.sendCrownChoice();
			}
		}
		if (!c.engine.equals(engine0)) {
			SpeechEngine.forConfig(c.engine, ChallengeSession.language).prepare(ChallengeSession.language);
		}
		ClientCompat.openScreen(this.minecraft, previous);
	}

	// ------------------------------------------------------------------ drawing

	/** Splits a text into lines that fit the width (on spaces; a word longer than a line is cut). */
	private List<String> wrap(String text, int width) {
		List<String> lines = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" ")) {
			String tryLine = line.length() == 0 ? word : line + " " + word;
			if (this.font.width(tryLine) <= width) {
				line.setLength(0);
				line.append(tryLine);
			} else {
				if (line.length() > 0) {
					lines.add(line.toString());
				}
				line.setLength(0);
				line.append(word);
			}
		}
		if (line.length() > 0) {
			lines.add(line.toString());
		}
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
		drawFrame(g);
		super.render(g, mouseX, mouseY, partialTick);
	*///?}
		int cx = this.width / 2, top = top();
		ClientCompat.centered(g, this.font, this.title.getString(), cx, top + 2, UiTheme.accent());
		// the explanation box: what the setting under the mouse (or picked with Tab) does
		AbstractWidget shown = null;
		for (AbstractWidget w : descriptions.keySet()) {
			if (w.isHovered()) {
				shown = w;
				break;
			}
		}
		if (shown == null) {
			for (AbstractWidget w : descriptions.keySet()) {
				if (w.isFocused()) {
					shown = w;
					break;
				}
			}
		}
		int bx = cx - 150, by = top + 190;
		ClientCompat.fill(g, bx, by, bx + 300, by + 32, 0xA0101018);
		List<String> lines = new ArrayList<>();
		int color = 0xFFDDDDE6;
		if (shown == null) {
			lines.addAll(wrap(I18n.get(tab.equals("advanced") ? "sayitenglish.settings.privacy" : "sayitenglish.menu.hint"), 292));
			color = 0xFF9A9AAA;
		} else {
			String d = descriptions.get(shown);
			// the mode's explanation names the two choices as the button shows them
			lines.addAll(wrap(d.equals("mode") ? I18n.get("sayitenglish.desc.mode", I18n.get("sayitenglish.mode.read"),
					I18n.get("sayitenglish.mode.recall")) : d.equals("time")
					? I18n.get("sayitenglish.desc.time") + " " + I18n.get("sayitenglish.desc.time_tries", Config.TRIES)
					: I18n.get("sayitenglish.desc." + d), 292));
		}
		for (int i = 0; i < Math.min(3, lines.size()); i++) {
			ClientCompat.text(g, this.font, lines.get(i), bx + 4, by + 3 + i * 10, color);
		}
		if (shown != null && serverRules.contains(shown) && lines.size() < 3) {
			ClientCompat.text(g, this.font, "⚑ " + I18n.get("sayitenglish.menu.server"), bx + 4, by + 3 + lines.size() * 10, 0xFFFFC94A);
		}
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
		int cx = this.width / 2, top = top();
		UiTheme.panel(g, cx - 158, top - 6, cx + 158, top + 228);
		UiTheme.line(g, cx - 152, cx + 152, top + 38);
	}
}
