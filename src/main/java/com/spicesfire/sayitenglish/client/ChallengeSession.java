package com.spicesfire.sayitenglish.client;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import com.spicesfire.sayitenglish.Config;
import com.spicesfire.sayitenglish.Packets;
import com.spicesfire.sayitenglish.Scorer;
import com.spicesfire.sayitenglish.platform.ClientPlatform;

import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundEvents;

/**
 * The challenge running on this client: the timer, the microphone + engine, the best score so far, and the
 * result banner afterwards. Engine callbacks arrive on background threads; everything visible is
 * decided on the main thread in {@link #tick()}.
 */
public final class ChallengeSession {
	private ChallengeSession() {
	}

	public static Packets.Challenge current;
	public static Words.Prompt prompt;
	public static long startedAt;
	/** Paused time (while the typing screen is open). */
	private static long pausedAt;
	public static volatile int best;
	public static volatile String heard = "";
	public static volatile String bestHeard = "";
	public static volatile boolean micOk;
	/** The audio thread has finished trying to open the microphone (so "no microphone" can be shown). */
	public static volatile boolean micTried;
	private static boolean micRequested;
	/** Bumped whenever a challenge ends, so late audio-thread work for an old challenge is dropped. */
	private static volatile int generation;
	/** Opens/closes the microphone and the recognizer off the render thread. */
	private static final ExecutorService AUDIO = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "sayitenglish-audio");
		t.setDaemon(true);
		return t;
	});
	private static SpeechEngine engine;
	private static volatile boolean passed;

	/** The last finished challenge, shown for a moment: words, score, success. */
	/** {@code spoken}: the best answer was said out loud (not typed, not picked), so it gets an accent rating. */
	public record Banner(String text, int score, boolean success, String kind, long shownAt, boolean spoken) {
	}

	public static Banner banner;
	/** The language being learned ({@link com.spicesfire.sayitenglish.Languages} code), synced from the server. */
	public static String language = "en";
	/**
	 * Randomize: the learned language, kept here while one question is asked in a random other language
	 * ({@link #language} then holds that one); null otherwise.
	 */
	private static String home;

	/** A Randomize question is being asked in a language other than the learned one. */
	public static boolean randomizing() {
		return home != null;
	}

	/** Randomize: the languages that can be heard right away, worked out at most once a minute (it reads the disk). */
	private static List<String> pool;
	private static long poolAt;
	private static String poolEngine = "";

	/**
	 * While the speech model of the question's language is loading (Randomize switches models, and the next question
	 * switches back), the clock waits: those seconds are not the player's. At most this long per question.
	 */
	private static final long MAX_FROZEN_MS = 15_000;
	private static long frozenMs, lastTickMs;
	/** The server asked which language to learn; the screen opens as soon as no other screen is open. */
	public static boolean askLanguage;
	/** Has the server sent this player's progress (and so the language) since joining? */
	public static boolean synced;
	/** Plausible wrong answers for the restricted recognizer. */
	private static List<String> alternatives = List.of();
	/** Words unlocked on the server (synced) — for the dictionary screen. */
	public static List<String> words = new ArrayList<>();
	public static List<Integer> scores = new ArrayList<>();
	/** When each word is reviewed next (epoch ms; -1 mastered, 0 not scheduled). */
	public static List<Long> due = new ArrayList<>();
	/** Creatures whose names were said (translation keys), for the bestiary. */
	public static List<String> mobs = new ArrayList<>();
	/** Today's goals: new words, extra questions, reviews (-1 = goals off). */
	public static List<Integer> goals = List.of(-1, -1, -1);
	/** How far each word is in its reviews (0 = just learned). */
	public static List<Integer> steps = new ArrayList<>();

	/**
	 * How well a word is known: 0 new (just learned), 1 familiar (passed its first review), 2 known (passed more),
	 * 3 master (passed the month-long review). -1 = not learned.
	 */
	public static int mastery(String itemId) {
		int i = words.indexOf(itemId);
		if (i < 0) {
			return -1;
		}
		if (i < due.size() && due.get(i) < 0) {
			return 3;
		}
		int step = i < steps.size() ? steps.get(i) : 0;
		return step <= 0 ? 0 : step == 1 ? 1 : 2;
	}
	public static int streak;
	/** The player's level (0 beginner, 1 intermediate, 2 advanced), synced from the server. */
	public static int level = 2;
	/** The last word shown (for the listen key after a challenge ended). */
	public static String lastTarget = "";
	public static int sentences;
	public static int lost;
	/** The four answers of a multiple-choice question (null = a normal, spoken challenge). */
	public static List<String> quiz;
	/** 1.3.8: a listening question: the pictures of the four answers (same order as {@link #quiz}); null otherwise. */
	public static List<net.minecraft.world.item.ItemStack> quizItems;
	/** 1.3.9: a reverse question: the learned word is shown and said, the answers are in the player's own language. */
	public static boolean quizReverse;
	/** The right answer of the multiple-choice question when it is not {@code prompt.target()} (reverse questions). */
	public static String quizRight;
	/** 1.3.9: the wrong answer taken away at half time as a hint (-1 = none yet). */
	public static int quizDimmed = -1;
	/** The quiz screen opened once by itself (after that only the type key opens it again). */
	public static boolean quizShown;
	private static volatile boolean answered;
	/** Different wrong things heard in this challenge; after three the teacher says the word slowly (once). */
	private static final java.util.Set<String> misses = java.util.concurrent.ConcurrentHashMap.newKeySet();
	private static volatile boolean helped;
	/** When the teacher stepped in (ms, 0 = not yet): for a while after that the timer runs at half speed. */
	private static volatile long helpedAt;
	private static final long SLOW_MS = 8000;
	private static final java.util.Random RANDOM = new java.util.Random();

	public static void start(Packets.Challenge c) {
		stop();
		if (Config.get().randomLanguage && (c.kind().equals("word") || c.kind().equals("block"))) {
			String pick = randomLanguage();
			if (pick != null && !pick.equals(language)) {
				home = language;
				language = pick;
				if (Words.untranslated(c.subject())) {
					goHome(); // no name for it in the random language: asked in the learned one, never in English
				}
			}
		}
		if ((Words.itemKind(c.kind()) && Words.untranslated(c.subject()))
				|| (c.kind().equals("mob") && Words.untranslatedKey(c.subject()))) {
			// a modded item without a name in the learned language: passed without asking
			goHome();
			ClientPlatform.I.sendToServer(new Packets.Result(c.id(), 100, ""));
			return;
		}
		if (c.kind().equals("sentence") && !Words.hasSentence(c.subject(), c.arg())) {
			// an action sentence the learned language has no translation for yet: skipped, nothing kept or punished
			ClientPlatform.I.sendToServer(new Packets.Result(c.id(), -1, ""));
			return;
		}
		Echo.reset();
		Speaker.newQuestion();
		current = c;
		prompt = Words.prompt(c);
		startedAt = System.currentTimeMillis();
		pausedAt = 0;
		frozenMs = 0;
		lastTickMs = 0;
		best = 0;
		bestSpoken = false;
		heard = "";
		bestHeard = "";
		passed = false;
		misses.clear();
		helped = false;
		retried = false;
		helpedAt = 0;
		banner = null;
		engine = SpeechEngine.forConfig(Config.get().engine, ChallengeSession.language);
		engine.prepare(language);
		alternatives = Words.alternatives(c, prompt.target());
		micOk = false;
		micTried = false;
		micRequested = false;
		answered = false;
		quizShown = false;
		quiz = Words.quizKind(c.kind()) ? Words.quizOptions(c, prompt) : null;
		quizItems = null;
		quizReverse = false;
		quizRight = null;
		quizDimmed = -1;
		// 1.3.8: a listening question (the word is said, the answer is a picture); 1.3.9: or a reverse one (the
		// learned word is shown, the answer is what it means): a third of the multiple-choice questions each
		int roll = RANDOM.nextInt(3);
		if (quiz != null && roll == 2 && Config.get().reverseQuiz && !Words.gameIsTarget()) {
			List<String> ids = Words.reverseOptions(c, prompt);
			if (ids != null) {
				List<String> names = new ArrayList<>();
				for (String id : ids) {
					names.add(id.equals(c.subject()) ? prompt.nativeText() : Words.word(id).nativeText());
				}
				quiz = names;
				quizReverse = true;
				quizRight = prompt.nativeText();
				Speaker.sayQuestion(prompt.target(), language);
			}
		}
		if (quiz != null && !quizReverse && roll == 1 && Config.get().listenQuiz && !Words.gameIsTarget() && !Speaker.silent(language)) {
			List<String> ids = Words.listenOptions(c, prompt);
			if (ids != null) {
				List<String> names = new ArrayList<>();
				List<net.minecraft.world.item.ItemStack> stacks = new ArrayList<>();
				for (String id : ids) {
					names.add(id.equals(c.subject()) ? prompt.target() : Words.inTarget(com.spicesfire.sayitenglish.ChallengeManager.item(id)));
					stacks.add(new net.minecraft.world.item.ItemStack(com.spicesfire.sayitenglish.ChallengeManager.item(id)));
				}
				quiz = names;
				quizItems = stacks;
				Speaker.sayQuestion(prompt.target(), language);
			}
		}
		tryListen();
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			mc.player.playSound(SoundEvents.NOTE_BLOCK_PLING.value(), 0.6f, 1.4f);
		}
	}

	/**
	 * Opens the microphone once the engine is ready (Vosk may still be downloading at the start). Opening the
	 * audio line and building the recognizer can take hundreds of milliseconds, so it happens on the audio
	 * thread — doing it on the render thread made the game stutter at every challenge. Tried once per challenge.
	 */
	private static void tryListen() {
		if (micRequested || current == null || quiz != null || !engine.ready()) {
			return;
		}
		micRequested = true;
		String target = prompt.target();
		SpeechEngine e = engine;
		int gen = generation;
		SpeechEngine.Request request = new SpeechEngine.Request(language, target, alternatives, guess -> {
			if (gen == generation) {
				offer(guess, target);
			}
		});
		AUDIO.execute(() -> {
			if (gen != generation) {
				return; // the challenge ended before the microphone got its turn
			}
			e.begin(request);
			boolean ok = Microphone.start(e::feed);
			if (!ok) {
				e.end();
			}
			if (gen != generation) {
				// ended while opening: close right away
				Microphone.stop();
				e.end();
				return;
			}
			micOk = ok;
			micTried = true;
		});
	}

	/** Closes the microphone and the engine on the audio thread (closing a line can block too). */
	private static void release() {
		generation++;
		micOk = false;
		SpeechEngine e = engine;
		AUDIO.execute(() -> {
			Microphone.stop();
			if (e != null) {
				e.end();
			}
		});
	}

	/**
	 * Did the restricted recognizer pick the target with some of its words missing? Vosk silently drops words its
	 * model does not know from a grammar ("redstone" for the German model), so the target can only come back
	 * shortened. Not when the shortened text is itself one of the wrong answers ("Fackel").
	 */
	private static boolean outOfVocabulary(String picked, String target) {
		List<String> p = Scorer.words(picked);
		List<String> t = Scorer.words(target);
		if (p.isEmpty() || p.size() >= t.size() || !t.containsAll(p)) {
			return false;
		}
		for (String alt : alternatives) {
			if (Scorer.words(alt).equals(p)) {
				return false;
			}
		}
		return true;
	}

	/** A typed answer. */
	public static void offer(String text, String target) {
		// most keyboards have no Chinese or Cyrillic letters: typing the reading ("mu gao", "dubovoye brevno")
		// counts too, compared without tone marks
		String reading = Romanizer.plain(target, language);
		if (reading != null && Scorer.score(text, reading, false) > Scorer.score(text, target, false)) {
			target = reading;
		}
		typing = true;
		try {
			offer(new SpeechEngine.Guess(text, -1), target);
		} finally {
			typing = false;
		}
	}

	/** A typed answer is being scored (it gets no accent rating). */
	private static boolean typing;
	/** The best answer so far was spoken. */
	private static volatile boolean bestSpoken;

	/**
	 * A guess. Free text is scored by comparing letters (and English sound). A pick of the restricted recognizer
	 * scores its confidence, but only when it picked the target itself — a wrong answer it picked is ignored.
	 */
	public static void offer(SpeechEngine.Guess guess, String target) {
		if (Speaker.busy()) {
			return; // the computer is reading the word aloud: what the microphone hears now is not the player
		}
		String text = guess.text();
		// Latin-script languages also get the English sound comparison: names like "Redstone-Fackel" carry
		// English loanwords a German model can only approximate ("rätstone")
		boolean eng = Words.learning().english() || target.chars().allMatch(ch -> ch < 0x250);
		int s = Scorer.score(text, target, eng);
		if ("ja".equals(language)) {
			// the recognizer may write in kanji what the game writes in katakana (鶴橋 / ツルハシ): compare readings
			s = Math.max(s, Scorer.score(Japanese.katakana(text), Japanese.katakana(target), false));
		} else if (com.spicesfire.sayitenglish.Languages.chinese(language)) {
			// same sound, different characters: the recognizer writes the more common word (项目 for 橡木)
			s = Math.max(s, Scorer.score(Romanizer.tones(text), Romanizer.tones(target), false));
		}
		if (guess.confidence() >= 0) {
			if (s < 95 && !outOfVocabulary(text, target)) {
				return;
			}
			s = (int) Math.round(Math.min(1.0, guess.confidence()) * 100);
		}
		heard = text;
		if (s >= best) {
			best = s;
			bestHeard = text;
			bestSpoken = !typing;
		}
		if (current != null && s >= current.passScore()) {
			passed = true;
		} else if (current != null && quiz == null && s < 60 && guess.confidence() == -1 && text.trim().length() > 1
				&& misses.add(text.trim().toLowerCase(java.util.Locale.ROOT)) && !helped
				&& misses.size() >= (triesMode() ? Config.TRIES - 1 : 3) && Config.get().teacher) {
			// three different wrong tries: the teacher steps in and says it slowly (the microphone does not
			// hear it: while the game speaks, the recognizer gets silence)
			helped = true;
			helpedAt = System.currentTimeMillis();
			String say = target;
			Minecraft.getInstance().execute(() -> {
				Teacher.talk();
				// syllable by syllable, slowly: "пше, нич, не"
				Speaker.say(Syllables.split(say, language), language, true);
			});
		}
	}

	/** A multiple-choice answer (0-3): right is 100, wrong is 0, and the challenge ends right away. */
	/** When the next multiple-choice question is asked (ms; 0 = not planned yet). */
	private static long nextQuiz;

	/**
	 * Between the spoken challenges, now and then: asks the server for a multiple-choice question about a learned
	 * word. Never while something else is asked or a screen is open.
	 */
	public static void planQuiz(boolean screenOpen) {
		int often = Config.get().quiz;
		long now = System.currentTimeMillis();
		if (often <= 0 || !synced || askLanguage || words.isEmpty() || Config.get().paused) {
			nextQuiz = 0;
			return;
		}
		// rarely 6-10 min, sometimes 3-5 min, often 1-2 min
		long min = often >= 100 ? 60_000 : often >= 50 ? 180_000 : 360_000;
		if (nextQuiz == 0) {
			nextQuiz = now + min + RANDOM.nextInt((int) (min * 2 / 3));
			return;
		}
		if (now < nextQuiz || current != null || screenOpen || banner != null) {
			return;
		}
		nextQuiz = now + min + RANDOM.nextInt((int) (min * 2 / 3));
		ClientPlatform.I.sendToServer(new Packets.Practice(1, ""));
	}

	/** 1.3.8: questions still to ask after the player went to bed (0 = none). */
	private static int bedLeft;
	private static boolean wasSleeping;
	/** No new bedtime question before this (ms): the server needs a moment to start the last one. */
	private static long bedNext;

	/**
	 * 1.3.8: going to bed asks three quick multiple-choice questions about learned words, one after the other
	 * (they go on after the night is skipped). Off in Settings › Rules, never while paused.
	 */
	public static void bedQuiz(Minecraft mc) {
		boolean sleeping = mc.player != null && mc.player.isSleeping();
		if (sleeping && !wasSleeping && Config.get().bedQuiz && synced && !askLanguage && !words.isEmpty()
				&& !Config.get().paused) {
			bedLeft = 3;
			bedNext = 0;
			SayItClient.message(net.minecraft.network.chat.Component.translatable("sayitenglish.quiz.bedtime")
					.withStyle(net.minecraft.ChatFormatting.AQUA), false);
		}
		wasSleeping = sleeping;
		long now = System.currentTimeMillis();
		if (bedLeft <= 0 || current != null || banner != null || now < bedNext || mc.player == null) {
			return;
		}
		if (ClientCompat.currentScreen(mc) != null && !(ClientCompat.currentScreen(mc) instanceof net.minecraft.client.gui.screens.InBedChatScreen)) {
			return;
		}
		bedLeft--;
		bedNext = now + 3000;
		ClientPlatform.I.sendToServer(new Packets.Practice(1, ""));
	}

	/** 1.3.9: the word could not be read aloud: a listening question becomes a written one (same answers). */
	static void noVoice(String lang) {
		if (current == null || quizItems == null || !language.equals(lang)) {
			return;
		}
		quizItems = null;
		Minecraft mc = Minecraft.getInstance();
		if (ClientCompat.currentScreen(mc) instanceof QuizScreen) {
			ClientCompat.openScreen(mc, new QuizScreen()); // its buttons showed only numbers
		}
	}

	public static void answer(int index) {
		if (current == null || quiz == null || index < 0 || index >= quiz.size() || index == quizDimmed || answered) {
			return;
		}
		String pick = quiz.get(index);
		boolean right = pick.equals(quizRight != null ? quizRight : prompt.target());
		best = right ? 100 : 0;
		bestHeard = pick;
		heard = pick;
		answered = true;
	}

	public static int secondsTotal() {
		return current == null ? 0 : triesMode() ? Config.NO_TIMER_LIMIT : current.seconds();
	}

	/** No timer: the word is lost after {@link Config#TRIES} different wrong tries (only finished ones count). */
	public static boolean triesMode() {
		return current != null && current.seconds() == 0;
	}

	/** Tries left in no-timer mode. */
	public static int triesLeft() {
		return Math.max(0, Config.TRIES - misses.size());
	}

	public static float remaining() {
		if (current == null) {
			return 0;
		}
		long now = pausedAt != 0 ? pausedAt : System.currentTimeMillis();
		long elapsed = now - startedAt;
		if (helpedAt > 0) {
			// the teacher is helping: eight seconds of half-speed time (four seconds more to answer)
			elapsed -= Math.max(0, Math.min(SLOW_MS, now - helpedAt)) / 2;
		}
		if (triesMode()) {
			return triesLeft() == 0 ? 0 : Math.max(0, Config.NO_TIMER_LIMIT - elapsed / 1000f);
		}
		return Math.max(0, current.seconds() - elapsed / 1000f);
	}

	/** The typing screen pauses the timer while it is open. */
	public static void pause(boolean paused) {
		if (current == null) {
			return;
		}
		if (paused && pausedAt == 0) {
			pausedAt = System.currentTimeMillis();
		} else if (!paused && pausedAt != 0) {
			startedAt += System.currentTimeMillis() - pausedAt;
			if (helpedAt > 0) {
				helpedAt += System.currentTimeMillis() - pausedAt;
			}
			pausedAt = 0;
		}
	}

	public static void tick() {
		if (current == null) {
			return;
		}
		engine.prepare(language);
		long nowMs = System.currentTimeMillis();
		if (lastTickMs != 0 && quiz == null && pausedAt == 0 && !engine.ready() && frozenMs < MAX_FROZEN_MS
				&& "sayitenglish.hud.loading_model".equals(engine.statusKey())) {
			long d = Math.min(nowMs - lastTickMs, MAX_FROZEN_MS - frozenMs);
			startedAt += d;
			frozenMs += d;
		}
		lastTickMs = nowMs;
		tryListen();
		if (quiz != null && quizDimmed < 0 && !answered && Config.get().quizHints && !triesMode()
				&& remaining() < secondsTotal() / 2f) {
			// 1.3.9: half the time is gone: one wrong answer is taken away
			List<Integer> wrong = new ArrayList<>();
			String right = quizRight != null ? quizRight : prompt.target();
			for (int i = 0; i < quiz.size(); i++) {
				if (!quiz.get(i).equals(right)) {
					wrong.add(i);
				}
			}
			if (!wrong.isEmpty()) {
				quizDimmed = wrong.get(RANDOM.nextInt(wrong.size()));
			}
		}
		long spare = 15_000L - frozenMs - (helpedAt > 0 ? SLOW_MS / 2 : 0);
		if (!passed && !answered && remaining() <= 0 && !retried && quiz == null && !triesMode() && micOk
				&& heard.isEmpty() && bestHeard.isEmpty() && spare >= 4_000L) {
			// 1.3.1: the microphone was open but nothing at all was understood: one more round, no penalty yet
			// (a second silence counts as usual, so staying quiet is no way out)
			retried = true;
			// the second round is at most 15 seconds: a 1.3.0 server ends a question on its own after its time + 20 s
			startedAt = nowMs - Math.max(0L, current.seconds() * 1000L - spare);
			helpedAt = 0;
			SayItClient.message(net.minecraft.network.chat.Component.translatable("sayitenglish.hud.retry"), true);
			return;
		}
		if (passed || answered || remaining() <= 0) {
			finish();
		}
	}

	/** This question already got its second round (nothing was heard in the first). */
	private static boolean retried;

	/** When the next exam is due (ms; 0 = not planned yet). */
	private static long nextExam;

	/**
	 * 1.3.1: every few minutes (Settings › Advanced) asks the server for a short exam about the words met lately, with
	 * the most missed words of the mistake book in it. Only between questions and with no screen open.
	 */
	public static void planExam(boolean screenOpen) {
		int minutes = Config.get().examMinutes;
		long now = System.currentTimeMillis();
		if (minutes <= 0 || !synced || askLanguage || words.size() < 3 || Config.get().paused) {
			nextExam = 0;
			return;
		}
		if (nextExam == 0) {
			nextExam = now + minutes * 60_000L;
			return;
		}
		if (now < nextExam || current != null || screenOpen || banner != null) {
			return;
		}
		nextExam = now + minutes * 60_000L;
		List<String> missed = Mistakes.list(language);
		String list = String.join(",", missed.subList(0, Math.min(5, missed.size())));
		if (list.length() > 250) {
			list = list.substring(0, list.lastIndexOf(',', 250) < 0 ? 0 : list.lastIndexOf(',', 250));
		}
		ClientPlatform.I.sendToServer(new Packets.Result(Packets.EXAM_ID, 0, list));
	}

	private static void finish() {
		Packets.Challenge c = current;
		release();
		boolean ok = best >= c.passScore();
		if (!bestHeard.isEmpty() && quiz == null) {
			Echo.keep(prompt.target(), language); // "hear yourself" plays this answer back
		}
		ClientPlatform.I.sendToServer(new Packets.Result(c.id(), best,
				bestHeard.length() > 200 ? bestHeard.substring(0, 200) : bestHeard));
		banner = new Banner(prompt.target(), best, ok, c.kind(), System.currentTimeMillis(), bestSpoken && quiz == null);
		lastTarget = prompt.target();
		Minecraft mc = Minecraft.getInstance();
		if (mc.player != null) {
			if (Config.get().teacher) {
				// the villager teacher answers: "hm!" or "hrm..."
				mc.player.playSound(ok ? SoundEvents.VILLAGER_YES : SoundEvents.VILLAGER_NO, 0.9f, 1.0f);
			} else {
				mc.player.playSound((ok ? SoundEvents.NOTE_BLOCK_CHIME : SoundEvents.NOTE_BLOCK_BASS).value(),
						0.8f, ok ? 1.2f : 0.6f);
			}
		}
		Teacher.react(ok);
		if (quiz == null || answered) {
			Mistakes.record(language, c.kind(), c.subject(), ok); // in the language it was asked in (Randomize too)
		}
		current = null;
		prompt = null;
		quiz = null;
		quizItems = null;
		quizReverse = false;
		quizRight = null;
		quizDimmed = -1;
		goHome();
		if (ClientCompat.currentScreen(mc) instanceof QuizScreen) {
			ClientCompat.openScreen(mc, null);
		}
	}

	/** The server ended the challenge (someone else won the word race): no answer is sent. */
	/** The server has 1.3.2 rules (it said so at join); reset when a world is left. */
	public static boolean server132;

	public static void cancel(Packets.Cancel c) {
		if (c.id() == Packets.SERVER_132_ID) {
			server132 = true;
			return;
		}
		if (current != null && current.id() == c.id()) {
			lastTarget = prompt.target();
			stop();
		}
	}

	/** Leaving the world: drop everything without reporting. */
	public static void stop() {
		release();
		current = null;
		prompt = null;
		quiz = null;
		quizItems = null;
		quizReverse = false;
		quizRight = null;
		quizDimmed = -1;
		goHome();
	}

	/** Back to the learned language after a Randomize question. */
	private static void goHome() {
		if (home != null) {
			language = home;
			home = null;
		}
	}

	/**
	 * Randomize: a random language for a new item, out of those this computer can hear right away — with the
	 * offline engine only the ones whose speech model is already downloaded (a 40-190 MB download would eat the
	 * answer time). Null when there are fewer than two.
	 */
	private static String randomLanguage() {
		String eng = Config.get().engine;
		long now = System.currentTimeMillis();
		if (pool == null || now - poolAt > 60_000 || !eng.equals(poolEngine)) {
			List<String> fresh = new ArrayList<>();
			for (com.spicesfire.sayitenglish.Languages.Lang l : com.spicesfire.sayitenglish.Languages.ALL) {
				if (!eng.equals("vosk") || (!l.voskModel().isEmpty() ? VoskEngine.downloaded(l.code())
						: LocalWhisperEngine.downloaded(l.code()))) {
					fresh.add(l.code());
				}
			}
			pool = fresh;
			poolAt = now;
			poolEngine = eng;
		}
		List<String> p = new ArrayList<>(pool);
		if (!p.contains(language)) {
			p.add(language);
		}
		return p.size() < 2 ? null : p.get(RANDOM.nextInt(p.size()));
	}

	public static void sync(Packets.Sync s) {
		if (!s.language().isEmpty()) {
			if (home != null) {
				home = s.language(); // a Randomize question is running: it goes back to the new choice afterwards
			} else {
				language = s.language();
			}
		}
		synced = true;
		words = new ArrayList<>(s.words());
		scores = new ArrayList<>(s.scores());
		due = new ArrayList<>(s.due());
		steps = new ArrayList<>(s.steps());
		mobs = new ArrayList<>(s.mobs());
		goals = s.goals();
		streak = s.streak();
		level = s.level();
		sentences = s.sentences();
		lost = s.lost();
	}
}
