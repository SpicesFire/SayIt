package com.spicesfire.sayitenglish;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.spicesfire.sayitenglish.platform.Platform;

/**
 * config/sayitenglish.json — read by both sides (in single player it is one file). Server rules
 * (penalty, timers, sentence frequency) and client options (speech engine, microphone, Groq key) live together.
 * The Groq key stays on this computer only.
 */
public final class Config {
	/** What happens to an item whose English name was not said in time. */
	public static final String[] PENALTIES = {"delete", "drop", "wipe", "effects", "hearts", "explosion", "mobs", "none"};

	/**
	 * 1.3.0: difficulty presets, each a set of game rules: penalty, extra penalty, hard-mode strikes, answer
	 * seconds, pass score. "custom" is whatever does not match one of them.
	 */
	public record Preset(String name, String penalty, String extraPenalty, int strikes, int seconds, int passScore) {
		public boolean matches(Config c) {
			return c.penalty.equals(penalty) && c.extraPenalty.equals(extraPenalty) && c.strikes == strikes
					&& c.wordSeconds == seconds && c.passScore == passScore;
		}

		public void apply(Config c) {
			c.penalty = penalty;
			c.extraPenalty = extraPenalty;
			c.strikes = strikes;
			c.wordSeconds = seconds;
			c.sentenceSeconds = Math.max(5, Math.min(90, Math.round(seconds * 4 / 3f)));
			c.passScore = passScore;
		}
	}

	public static final List<Preset> PRESETS = List.of(
			new Preset("beginner", "none", "none", 0, 30, 60),
			new Preset("normal", "delete", "none", 0, 12, 75),
			new Preset("hard", "delete", "effects", 0, 8, 80),
			// HARDCORE: a missed item is wiped from the world around you and banned; three misses in a row kill
			new Preset("hardcore", "wipe", "hearts", 3, 8, 85),
			// 1.3.3 CHALLENGE ("Minecraft, but I must speak …" videos): say every new item in 12 seconds at 80%, or
			// every copy of it is deleted. /sayit run shows the tally; killing the Ender Dragon shows it by itself.
			new Preset("challenge", "delete", "none", 0, 12, 80));

	/** The preset these rules match, or "custom". */
	public String preset() {
		for (Preset p : PRESETS) {
			if (p.matches(this)) {
				return p.name();
			}
		}
		return "custom";
	}
	/**
	 * 1.3.1: when an item counts as known. "permanent": once said right, never asked again (only reviewed);
	 * "every": every time more of it comes into the inventory; "held": known while it is carried, asked again once
	 * it has left the inventory and comes back.
	 */
	public static final String[] UNLOCKS = {"permanent", "every", "held"};
	/** 1.3.1: minutes between two exams (a short test about the words met lately); 0 = off. */
	public static final int[] EXAM_MINUTES = {0, 10, 20, 30};
	/** Hard mode: this many wrong answers in a row and the player dies (0 = off). */
	public static final int[] STRIKES = {0, 1, 3, 5};
	/** Multiple-choice questions between the spoken ones: off, rarely, sometimes, often. */
	public static final int[] QUIZ = {0, 25, 50, 100};
	/** Seconds to say an item's name, picked in Game rules (a sentence gets a third more). */
	public static final int[] ANSWER_SECONDS = {8, 12, 20, 30, 0};
	/** "No timer" (answer time 0): a word is lost after this many wrong tries instead. */
	public static final int TRIES = 3;
	/** With no timer, a question still ends after this long (the player may never speak). */
	public static final int NO_TIMER_LIMIT = 120;
	/** A second penalty that hits the player on top of the main one (none, effects, hearts, explosion). */
	public static final String[] EXTRA_PENALTIES = {"none", "effects", "hearts", "explosion", "mobs"};
	/** How often learned items in the inventory come back as a practice word: normal (spaced reviews only) or often. */
	public static final String[] REPEATS = {"normal", "often"};
	/** Chance (%) that the block the player looks at is asked, checked every few seconds; 0 = off. */
	public static final int[] LOOK_CHANCES = {0, 10, 25, 50};
	/** Who reads words aloud: the computer's own voices, Piper (natural, offline, downloaded once) or ElevenLabs (own key). */
	public static final String[] TTS_ENGINES = {"piper", "system", "elevenlabs"};
	// 1.3.7: "piper" is the built-in voice (Piper voices run inside the game with sherpa-onnx, nothing to install)
	/** Who the teacher is and how it sounds: a woman, a man, a child or an elderly villager. */
	public static final String[] VOICE_TYPES = {"woman", "man", "child", "elder"};
	/** A premade ElevenLabs voice that speaks every language ("George"). */
	public static final String ELEVEN_DEFAULT_VOICE = "JBFqnCBsd6RMkjVDRZzb";
	/** Where the challenge panel is drawn. */
	public static final String[] HUD_POSITIONS = {"top_left", "top_center", "top_right", "middle_left", "middle_right"};
	/** Speech engines: offline Vosk, Groq Whisper (needs a key), or typing only. */
	public static final String[] ENGINES = {"vosk", "groq", "typing"};
	/** How the prompt is shown: "read" shows the English (pronunciation practice); "recall" shows only your language at first. */
	public static final String[] MODES = {"read", "recall"};
	/** What is shown under Japanese words: furigana + romaji, only one of them, or nothing. */
	public static final String[] JAPANESE_READINGS = {"both", "furigana", "romaji", "none"};

	// ---- server rules ----
	public String penalty = "delete";
	/** See {@link #UNLOCKS}: a server rule. */
	public String unlock = "permanent";
	/** Client: see {@link #EXAM_MINUTES}. */
	public int examMinutes = 20;
	/** A second penalty on top of {@link #penalty} (see {@link #EXTRA_PENALTIES}). */
	public String extraPenalty = "none";
	/**
	 * Bestiary rule: a creature whose name has not been said yet cannot be hit (animals), tamed, bred or fed until
	 * its name is said; hostile ones can always be fought, their name is asked at the first hit. Off by default.
	 */
	public boolean creatureLock = false;
	/** At a villager's trade screen, one of its trades is asked; said right, it gets cheaper. */
	public boolean trades = true;
	/**
	 * Russian and Ukrainian readings spelled the way the player's own (game) language writes sounds ("own":
	 * Пшеничне → Pşeniçne for a Turkish game, Pschenytschne for a German one) or in the usual English-based letters.
	 */
	public String readingLetters = "own";
	/** Traditional Chinese: the reading line in Zhuyin (ㄅㄆㄇㄈ, as taught in Taiwan) or pinyin. */
	public String chineseReading = "zhuyin";
	/** See {@link #REPEATS}. */
	public String repeat = "normal";
	/** See {@link #LOOK_CHANCES}. */
	public int lookChance = 0;
	/** A right answer gives a short good effect (speed, jump boost, haste, luck, regeneration). */
	public boolean rewards = true;
	/** Hard mode ("learn or die"): wrong answers in a row until the player dies; 0 = off. */
	public int strikes = 0;
	/** Seconds to say an item's name. */
	public int wordSeconds = 12;
	/** Seconds to say a sentence. */
	public int sentenceSeconds = 16;
	/** Minimum score (0-100) that counts as said correctly. */
	public int passScore = 75;
	/** Sentence challenges on/off and the minimum gap between two of them (seconds). */
	public boolean sentences = true;
	public int sentenceCooldown = 120;
	/** Everyday action sentences (swimming, riding, eating …): this player's own switch, sent to the server. */
	public boolean actions = true;
	/** XP for a correct sentence / a correct practice word. */
	public int sentenceXp = 7;
	/** Learned words come back for a review (1 day, 3 days, a week, a month; never punished) and the minimum gap between two reviews (seconds). */
	public boolean reviews = true;
	public int reviewCooldown = 300;
	/** Short extra challenges: numbers (how many items), colours and the names of new biomes. */
	public boolean numbers = true;
	public boolean colors = true;
	public boolean biomes = true;
	/** The names of creatures met for the first time (Pokémon too, with Cobblemon). */
	public boolean creatures = true;
	/** The best speaker on a server (2+ players) wears a crown. */
	public boolean crown = true;
	/** Give a new player the Pocket Dictionary. */
	public boolean giveDictionary = true;
	/** A new Pocket Dictionary after dying, when the player has none left. */
	public boolean dictionaryOnRespawn = true;
	/** Daily goals (5 new words, 2 extra questions, 3 reviews): done, they give 2 levels and 3 emeralds. */
	public boolean dailyGoals = true;
	/** 1.2.0: the first-start guide was shown (it opens once, after the language is chosen). */
	public boolean guideSeen = false;
	/** 1.3.2: the first-start "Do you have a microphone?" question was answered (no microphone = typing only). */
	public boolean micAsked = false;
	/** 1.3.2, client: a short line with SayIt's keys in the chat when joining a world. */
	public boolean joinTips = true;
	/** Keeping the daily streak gives a little XP every day and a diamond every 7th day. */
	public boolean streakRewards = true;
	/** 1.3.9: right answers in a row: regeneration every 5th, golden hearts every 10th. */
	public boolean comboRewards = true;
	/** Items that are never asked (registry ids, e.g. "minecraft:dirt"). */
	public List<String> exempt = new ArrayList<>(List.of("minecraft:air"));

	// ---- client options ----
	public String engine = "vosk";
	public String mode = "read";
	public String japaneseReading = "both";
	/** 1.3.6 (Discord idea #10): furigana only over kanji; katakana and hiragana stay as they are (木のツルハシ → きのツルハシ). */
	public boolean furiganaKanjiOnly = false;
	/** Spaces between Japanese words and particles in the reading (き の つるはし · ki no tsuruhashi). */
	public boolean japaneseSpaces = false;
	/** The reading line (pinyin, romanized Korean, Russian, Ukrainian) under the word; Japanese has its own setting. */
	public boolean readings = true;
	/** Client: the teacher talks now and then (0 off, 1 sometimes, 2 often). */
	public int teacherTalk = 1;
	/** Client: SayIt paused by this player (pause key): no questions, reviews or penalties until resumed. */
	public boolean paused = false;
	/** Client: wear the crown when you are the best speaker on the server (others see it). */
	public boolean wearCrown = true;
	/**
	 * Now and then a multiple-choice question (pick 1-4) about a learned word, on its own between the spoken
	 * challenges: 0 off, 25 rarely (6-10 min), 50 sometimes (3-5 min), 100 often (1-2 min).
	 */
	public int quiz = 50;
	/** 1.3.8: some multiple-choice questions are listening ones: the teacher says the word, the player picks its picture. */
	public boolean listenQuiz = true;
	/** 1.3.9: some multiple-choice questions go the other way: the learned word is shown, pick what it means. */
	public boolean reverseQuiz = true;
	/** 1.3.9: at half time a multiple-choice question takes one wrong answer away. */
	public boolean quizHints = true;
	/** 1.3.8: going to bed asks three quick review questions. */
	public boolean bedQuiz = true;
	/** 1.3.8: the reading line under the word fades away once the word is known (two reviews passed); the peek key shows it. */
	public boolean fadeReadings = true;
	/** The villager teacher in the corner of the challenge panel, who reacts to your answers. */
	public boolean teacher = true;
	/**
	 * Multiple choice with the mouse: the question window opens by itself. Off (default): the answers stay in the
	 * panel and are picked with the answer keys (keypad 1-4), so a click in the game never answers by accident.
	 */
	public boolean quizMouse = false;
	/** Where the challenge panel sits on the screen (see {@link #HUD_POSITIONS}). */
	public String hudPosition = "top_left";
	/** "custom" position: where the panel was dragged, as a fraction (0-1) of the free room across and down. */
	public float hudX = 0f, hudY = 0f;
	/** The teacher on a spot of its own (dragged there) instead of next to the panel. */
	public boolean teacherFree = false;
	public float teacherX = 0f, teacherY = 0f;
	/** In sentences, the word that names the thing (the item, the mob) is coloured. */
	public boolean highlight = true;
	/** 1.3.6: SayIt's menu colour (UiTheme.THEMES). */
	public String menuTheme = "gold";
	/** See {@link #TTS_ENGINES}. */
	public String ttsEngine = "piper";
	/** 1.3.3: Piper (a program downloaded from GitHub) is only downloaded and run after the player agreed on a screen. */
	public boolean piperConsent = false;
	/** 1.3.4: the player agreed (on a screen) that SayIt may download the speech models it needs. */
	public boolean modelConsent = false;
	/** 1.3.7: the player agreed (on a screen) that SayIt may download the built-in voice of the learned language. */
	public boolean voiceConsent = false;
	/** 1.3.5: what the talking teacher talks about (Settings › Display › What the teacher talks about). */
	public boolean talkWeather = true, talkItems = true, talkMoves = true, talkRides = true, talkFood = true;
	/** 1.3.5: once per game, say in chat when a newer SayIt is out (reads spicesfire.com/sayit/updates.json). */
	public boolean updateNotice = true;
	/** 1.3.6: on a server, a small list in the corner shows what the other players are asked. */
	public boolean showOthers = true;
	/**
	 * 1.3.6: the winter season (December to 6 January): the teacher's Santa-style winter look, snow on the menus and,
	 * from 20 December, a daily holiday greeting with a small gift (see {@link Holiday}).
	 */
	public boolean holidays = true;
	/** See {@link #VOICE_TYPES}. */
	public String voiceType = "woman";
	/** ElevenLabs API key (stays on this computer); ELEVENLABS_API_KEY environment variable is also checked. */
	public String elevenKey = "";
	/** ElevenLabs voice id; empty = {@link #ELEVEN_DEFAULT_VOICE}. */
	public String elevenVoice = "";
	/**
	 * Immersion: the names of learned items and blocks show in the learned language everywhere in the game
	 * (inventory, tooltips, chat, advancements); everything not learned yet stays in the player's own language.
	 */
	public boolean immersion = false;
	/** 1.3.0: the region chosen per language (language code → Minecraft file, e.g. "es" → "es_mx"); missing = the main one. */
	public java.util.Map<String, String> dialects = new java.util.HashMap<>();
	/** 1.3.0: Randomize: every new item is asked in a random one of the languages whose speech model is on this computer. */
	public boolean randomLanguage = false;
	/** The reading voice chosen per language (language code → voice name); missing = the first voice found. */
	public java.util.Map<String, String> voices = new java.util.HashMap<>();
	/** Recording device name; empty = system default. */
	public String microphone = "";
	/** Groq API key (gsk_…), only for the "groq" engine. GROQ_API_KEY environment variable is also checked. */
	public String groqKey = "";
	public String groqModel = "whisper-large-v3-turbo";
	/** Where the Vosk models are downloaded from (+ model name + ".zip"). */
	public String voskModelBase = "https://alphacephei.com/vosk/models/";

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Config instance;

	public static synchronized Config get() {
		if (instance == null) {
			instance = load();
		}
		return instance;
	}

	public String effectiveGroqKey() {
		if (groqKey != null && !groqKey.isBlank()) {
			return groqKey.trim();
		}
		String env = System.getenv("GROQ_API_KEY");
		return env == null ? "" : env.trim();
	}

	private static Path file() {
		return Platform.I.configDir().resolve(SayIt.MOD_ID + ".json");
	}

	private static Config load() {
		Path f = file();
		Config c = null;
		if (Files.exists(f)) {
			try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
				c = GSON.fromJson(r, Config.class);
			} catch (IOException | RuntimeException e) {
				SayIt.LOGGER.warn("Could not read {}, using defaults: {}", f, e.getMessage());
			}
		}
		if (c == null) {
			c = new Config();
		}
		c.clamp();
		save(c);
		return c;
	}

	private void clamp() {
		if (!List.of(PENALTIES).contains(penalty)) penalty = "delete";
		if (!List.of(EXTRA_PENALTIES).contains(extraPenalty)) extraPenalty = "none";
		if (!List.of(UNLOCKS).contains(unlock)) unlock = "permanent";
		examMinutes = Math.max(0, Math.min(120, examMinutes));
		if (!List.of(REPEATS).contains(repeat)) repeat = "normal";
		lookChance = Math.max(0, Math.min(100, lookChance));
		if (voices == null) voices = new java.util.HashMap<>();
		if (dialects == null) dialects = new java.util.HashMap<>();
		if (!List.of(TTS_ENGINES).contains(ttsEngine)) ttsEngine = "system";
		if (!List.of(VOICE_TYPES).contains(voiceType)) voiceType = "woman";
		if (menuTheme == null || !List.of(com.spicesfire.sayitenglish.client.UiTheme.THEMES).contains(menuTheme)) menuTheme = "gold";
		if (elevenKey == null) elevenKey = "";
		if (elevenVoice == null) elevenVoice = "";
		if (!List.of(ENGINES).contains(engine)) engine = "vosk";
		if (!List.of(MODES).contains(mode)) mode = "read";
		if (!List.of(JAPANESE_READINGS).contains(japaneseReading)) japaneseReading = "both";
		if (!List.of(HUD_POSITIONS).contains(hudPosition) && !"custom".equals(hudPosition)) hudPosition = "top_left";
		hudX = Math.max(0f, Math.min(1f, hudX));
		hudY = Math.max(0f, Math.min(1f, hudY));
		teacherX = Math.max(0f, Math.min(1f, teacherX));
		teacherY = Math.max(0f, Math.min(1f, teacherY));
		// 0 = no timer (3 tries)
		wordSeconds = wordSeconds == 0 ? 0 : Math.max(4, Math.min(60, wordSeconds));
		sentenceSeconds = wordSeconds == 0 ? 0 : Math.max(5, Math.min(90, sentenceSeconds));
		passScore = Math.max(30, Math.min(100, passScore));
		sentenceCooldown = Math.max(15, sentenceCooldown);
		reviewCooldown = Math.max(30, reviewCooldown);
		strikes = Math.max(0, Math.min(10, strikes));
		quiz = Math.max(0, Math.min(100, quiz));
		if (exempt == null) exempt = new ArrayList<>();
		if (microphone == null) microphone = "";
		if (groqKey == null) groqKey = "";
	}

	public static synchronized void save(Config c) {
		instance = c;
		Path f = file();
		try {
			Files.createDirectories(f.getParent());
			try (Writer w = Files.newBufferedWriter(f, StandardCharsets.UTF_8)) {
				GSON.toJson(c, w);
			}
		} catch (IOException e) {
			SayIt.LOGGER.warn("Could not write {}: {}", f, e.getMessage());
		}
	}
}
