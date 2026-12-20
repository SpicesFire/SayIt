package com.spicesfire.sayitenglish.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.spicesfire.sayitenglish.Config;
import com.spicesfire.sayitenglish.DictionaryItem;
import com.spicesfire.sayitenglish.Packets;
import com.spicesfire.sayitenglish.SayIt;
import com.spicesfire.sayitenglish.platform.ClientPlatform;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;

/** Client-only setup: renderers, HUD, keys, S2C receivers. Never loaded on a dedicated server. */
public final class SayItClient {
	private SayItClient() {
	}

	private static KeyMapping typeKey;
	private static KeyMapping settingsKey;
	private static KeyMapping listenKey;
	private static KeyMapping slowKey;
	/** Multiple-choice answers 1-4 (keypad by default: the number row picks hotbar slots). */
	private static final KeyMapping[] answerKeys = new KeyMapping[4];
	/** Opens the Pocket Dictionary without carrying it (it is lost on death). */
	private static KeyMapping dictionaryKey;
	/** Names the block or creature you look at in the language you learn, and reads it aloud. */
	private static KeyMapping lookKey;
	/** Pauses SayIt and starts it again (no questions while paused). */
	private static KeyMapping pauseKey;
	/** Hear yourself: your last answer, then the teacher's voice. */
	private static KeyMapping compareKey;
	/** 1.3.5: hold to see the reading line while readings are turned off. */
	static KeyMapping peekKey;
	/** 1.3.7: held, immersion shows every name in your own language for a moment (also in the inventory). */
	static KeyMapping ownKey;

	public static void init() {
		ClientPlatform c = ClientPlatform.I;
		typeKey = ClientCompat.key("key.sayitenglish.type", InputConstants.KEY_Y);
		c.registerKey(typeKey);
		settingsKey = ClientCompat.key("key.sayitenglish.settings", InputConstants.KEY_U);
		c.registerKey(settingsKey);
		listenKey = ClientCompat.key("key.sayitenglish.listen", InputConstants.KEY_I);
		c.registerKey(listenKey);
		slowKey = ClientCompat.key("key.sayitenglish.listen_slow", InputConstants.KEY_K);
		c.registerKey(slowKey);
		for (int i = 0; i < 4; i++) {
			answerKeys[i] = ClientCompat.key("key.sayitenglish.answer" + (i + 1), InputConstants.KEY_NUMPAD1 + i);
			c.registerKey(answerKeys[i]);
		}
		dictionaryKey = ClientCompat.key("key.sayitenglish.dictionary", InputConstants.KEY_O);
		c.registerKey(dictionaryKey);
		lookKey = ClientCompat.key("key.sayitenglish.look", InputConstants.KEY_N);
		c.registerKey(lookKey);
		pauseKey = ClientCompat.key("key.sayitenglish.pause", InputConstants.KEY_B);
		c.registerKey(pauseKey);
		compareKey = ClientCompat.key("key.sayitenglish.compare", InputConstants.KEY_H);
		c.registerKey(compareKey);
		peekKey = ClientCompat.key("key.sayitenglish.peek", InputConstants.KEY_RSHIFT);
		c.registerKey(peekKey);
		ownKey = ClientCompat.key("key.sayitenglish.own_language", InputConstants.KEY_LALT);
		c.registerKey(ownKey);
		c.playerLayer(renderer -> new CrownLayer(renderer));
		c.hudLayer(SayIt.id("challenge"), ChallengeHud::render);
		c.onScreenDrawn(ChallengeHud::overScreen);
		c.settingsScreen(SettingsScreen::new);

		c.receivePacket(Packets.Challenge.TYPE, ChallengeSession::start);
		c.receivePacket(Packets.Sync.TYPE, s -> {
			boolean first = !ChallengeSession.synced;
			ChallengeSession.sync(s);
			if (first) {
				sendCrownChoice();
			}
		});
		c.receivePacket(Packets.Crown.TYPE, p -> CrownLayer.wearer = p.player().isEmpty() ? null : java.util.UUID.fromString(p.player()));
		c.receivePacket(Packets.Cancel.TYPE, ChallengeSession::cancel);
		c.receivePacket(Packets.ProgressReply.TYPE, ProgressFiles::reply);
		c.receivePacket(Packets.Others.TYPE, p -> OthersHud.entries = p.entries());
		c.receivePacket(Packets.AskLanguage.TYPE, p -> ChallengeSession.askLanguage = true);
		c.onWorldLeave(() -> {
			ChallengeSession.stop();
			ChallengeSession.banner = null;
			Immersion.off();
			TeacherTalk.forget();
			Words.forget();
			prepared = "";
			ChallengeSession.server132 = false;
			ChallengeSession.synced = false;
			ChallengeSession.askLanguage = false;
			CrownLayer.wearer = null;
		});
		c.onClientTickEnd(SayItClient::tick);
		c.onItemTooltip(SayItClient::tooltip);

		DictionaryItem.openScreen = () -> Minecraft.getInstance().execute(
				() -> ClientCompat.openScreen(Minecraft.getInstance(), new DictionaryScreen()));
	}

	/**
	 * A learned item's tooltip also shows its name in the learned language (and how it is read), under the
	 * normal name — unless the game is already in that language.
	 */
	private static void tooltip(net.minecraft.world.item.ItemStack stack, java.util.List<net.minecraft.network.chat.Component> lines) {
		if (stack.isEmpty() || lines.isEmpty() || !ChallengeSession.synced
				|| !ChallengeSession.words.contains(com.spicesfire.sayitenglish.ChallengeManager.itemId(stack.getItem())) || Words.gameIsTarget()) {
			return;
		}
		String name = Words.inTarget(stack.getItem());
		if (name == null) {
			return;
		}
		String reading = Romanizer.of(name, Words.learning().code());
		String text;
		if (Immersion.base() != null) {
			// immersion: the name above is already in the learned language, so the reading and your own word go here
			String own = Words.local(stack.getHoverName());
			text = (reading == null || reading.isEmpty() ? "" : reading + " · ") + own;
		} else {
			text = reading == null || reading.isEmpty() ? name : name + " · " + reading;
		}
		lines.add(1, net.minecraft.network.chat.Component.literal(text)
				.withStyle(net.minecraft.ChatFormatting.AQUA));
	}

	/** The language whose speech model and names were last prepared ("" = none yet in this world). */
	private static String prepared = "";

	/** The macOS microphone help went to chat already (once per game start). */
	private static boolean macHelpShown;

	private static boolean keysChecked;

	/** 1.3.9: up to 1.3.8 the answer keys were saved as keys that do not exist on 26.3 and newer: back to keypad 1-4. */
	private static void repairAnswerKeys(Minecraft mc) {
		boolean changed = false;
		for (int i = 0; i < 4; i++) {
			if (answerKeys[i].saveString().equals("key.keyboard." + (321 + i))) {
				answerKeys[i].setKey(answerKeys[i].getDefaultKey());
				changed = true;
			}
		}
		if (changed) {
			KeyMapping.resetMapping();
			mc.options.save();
		}
	}

	private static void tick() {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			OthersHud.entries = java.util.List.of(); // left the server: its list goes with it
			return;
		}
		if (!keysChecked) { // in a world, not at the first tick: Forge loads the saved keys later than that
			keysChecked = true;
			repairAnswerKeys(mc);
		}
		if (Microphone.deadSilent && !macHelpShown && Microphone.silentKey().endsWith("_mac")) {
			// the Minecraft launcher never asks macOS for the microphone, so it is often missing from the list in
			// System Settings: starting it from Terminal once makes macOS ask. Chat wraps the long text.
			macHelpShown = true;
			message(net.minecraft.network.chat.Component.translatable("sayitenglish.mic.mac_terminal",
					"/Applications/Minecraft.app/Contents/MacOS/launcher"), false);
		}
		if (ChallengeSession.askLanguage) {
			if (ClientCompat.currentScreen(mc) == null) {
				ClientCompat.openScreen(mc, new LanguageScreen(null));
			}
		} else if (ChallengeSession.synced && !Config.get().guideSeen && ClientCompat.currentScreen(mc) == null
				&& ChallengeSession.current == null && mc.player != null) {
			ClientCompat.openScreen(mc, new GuideScreen(null)); // once, after the language is chosen
		} else if (ChallengeSession.synced && !prepared.equals(ChallengeSession.language) && !ChallengeSession.randomizing()) {
			// load (and, the very first time, download) the language's speech model and read its names as soon as the
			// server has said which language this player learns
			boolean firstHere = prepared.isEmpty();
			prepared = ChallengeSession.language;
			Words.preload();
			if (firstHere && Config.get().joinTips && Config.get().guideSeen) {
				// 1.3.2: one line with the keys that matter, once per world (Settings › Display turns it off)
				message(net.minecraft.network.chat.Component.translatable("sayitenglish.tips.keys",
						settingsKey.getTranslatedKeyMessage(), pauseKey.getTranslatedKeyMessage(),
						typeKey.getTranslatedKeyMessage(), dictionaryKey.getTranslatedKeyMessage(),
						listenKey.getTranslatedKeyMessage()).withStyle(net.minecraft.ChatFormatting.GRAY), false);
			}
		}
		DownloadAsk.tick(mc); // 1.3.4: "download the speech model?" once nothing else is on screen
		if (ChallengeSession.synced) {
			UpdateNotice.check(); // 1.3.5: once per game, in the background
		}
		Immersion.peek(ownKey);
		if (mc.level != null && mc.level.getGameTime() % 20 == 0) {
			Immersion.update();
			TeacherTalk.tick(mc);
		}
		if (ChallengeSession.synced && !ChallengeSession.askLanguage && (Config.get().micAsked || Config.get().guideSeen)) {
			SpeechEngine.forConfig(Config.get().engine, ChallengeSession.language).prepare(ChallengeSession.language);
		}
		while (typeKey.consumeClick()) {
			if (ChallengeSession.current != null && ClientCompat.currentScreen(mc) == null) {
				ClientCompat.openScreen(mc, ChallengeSession.quiz != null ? new QuizScreen() : new TypeAnswerScreen());
			}
		}
		ChallengeSession.planQuiz(ClientCompat.currentScreen(mc) != null);
		ChallengeSession.bedQuiz(mc);
		ChallengeSession.planExam(ClientCompat.currentScreen(mc) != null);
		for (int i = 0; i < 4; i++) {
			while (answerKeys[i].consumeClick()) {
				if (ChallengeSession.quiz != null) {
					ChallengeSession.answer(i);
				}
			}
		}
		while (lookKey.consumeClick()) {
			if (ChallengeSession.synced) {
				lookName(mc);
			}
		}
		while (dictionaryKey.consumeClick()) {
			if (ChallengeSession.synced && ClientCompat.currentScreen(mc) == null) {
				ClientCompat.openScreen(mc, new DictionaryScreen());
			}
		}
		// the question window opens by itself only for players who answer with the mouse
		if (Config.get().quizMouse && ChallengeSession.quiz != null && !ChallengeSession.quizShown
				&& ClientCompat.currentScreen(mc) == null) {
			ChallengeSession.quizShown = true;
			ClientCompat.openScreen(mc, new QuizScreen());
		}
		CrownLayer.tick(mc);
		while (listenKey.consumeClick()) {
			listen(false);
		}
		while (compareKey.consumeClick()) {
			Echo.play();
		}
		while (pauseKey.consumeClick()) {
			setPaused(!Config.get().paused);
		}
		while (slowKey.consumeClick()) {
			listen(true);
		}
		while (settingsKey.consumeClick()) {
			if (ClientCompat.currentScreen(mc) == null) {
				ClientCompat.openScreen(mc, new SettingsScreen(null));
			}
		}
		ChallengeSession.tick();
	}

	/** The listen key: reads the word of the challenge (or the last one) aloud; slowly with the slow key. */
	public static void listen(boolean slow) {
		String text = ChallengeSession.lastTarget;
		if (ChallengeSession.current != null && ChallengeSession.prompt != null) {
			boolean recall = Config.get().mode.equals("recall") && !Words.gameIsTarget();
			if (recall && ChallengeSession.quizItems == null && !ChallengeSession.quizReverse && ChallengeSession.remaining() / Math.max(1, ChallengeSession.secondsTotal()) >= 0.5f) {
				// in recall mode the word is still hidden: hearing it would give it away
				message(net.minecraft.network.chat.Component.translatable("sayitenglish.tts.after_hint"), true);
				return;
			}
			text = ChallengeSession.prompt.target();
		}
		Speaker.say(text, ChallengeSession.language, slow);
	}

	/** A message to this player: in the chat, or over the hotbar. */
	public static void message(net.minecraft.network.chat.Component text, boolean overHotbar) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) {
			return;
		}
		//? if >=26.1 {
		if (overHotbar) {
			mc.player.sendOverlayMessage(text);
		} else {
			mc.player.sendSystemMessage(text);
		}
		//?} else {
		/*mc.player.displayClientMessage(text, overHotbar);
		*///?}
	}

	/** Tells the server whether this player wants to wear the crown (on join and after Settings are saved). */
	public static void sendCrownChoice() {
		if (ClientPlatform.I.serverHasChannel(Packets.SetCrown.TYPE)) {
			ClientPlatform.I.sendToServer(new Packets.SetCrown(Config.get().wearCrown, -1));
		}
		sendFeatures();
		sendPause();
	}

	/** Tells the server this client knows action sentences, and whether the player wants them (an older server ignores it). */
	public static void sendFeatures() {
		if (ClientPlatform.I.serverHasChannel(Packets.Result.TYPE)) {
			ClientPlatform.I.sendToServer(new Packets.Result(Packets.FEATURES_ID,
					1 | (Config.get().actions ? 2 : 0) | Packets.KNOWS_SMELT, "features"));
		}
	}

	/** Pauses or resumes SayIt for this player (pause key or Settings), with a note over the hotbar. */
	public static void setPaused(boolean paused) {
		Config c = Config.get();
		c.paused = paused;
		Config.save(c);
		sendPause();
		if (paused) {
			ChallengeSession.stop();
		}
		message(net.minecraft.network.chat.Component.translatable(paused ? "sayitenglish.chat.paused" : "sayitenglish.chat.resumed",
				pauseKeyName()), true);
	}

	private static void sendPause() {
		if (Minecraft.getInstance().getConnection() != null && ClientPlatform.I.serverHasChannel(Packets.SetPause.TYPE)) {
			ClientPlatform.I.sendToServer(new Packets.SetPause(Config.get().paused));
		}
	}

	public static String pauseKeyName() {
		return pauseKey == null ? "B" : pauseKey.getTranslatedKeyMessage().getString();
	}

	/** Is the peek key held right now (also while a screen is open)? */
	public static boolean peekHeld() {
		return peekKey != null && Immersion.held(peekKey);
	}

	public static String listenKeyName() {
		return listenKey == null ? "I" : listenKey.getTranslatedKeyMessage().getString();
	}

	/**
	 * The look key: what you look at (a block or a creature), in the language you learn, with its reading and your
	 * own word for it, over the hotbar; then read aloud. Just a look-up: nothing is asked or taken.
	 */
	private static void lookName(Minecraft mc) {
		net.minecraft.network.chat.Component name = null;
		net.minecraft.world.phys.HitResult hit = mc.hitResult;
		if (hit instanceof net.minecraft.world.phys.BlockHitResult b && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK
				&& mc.level != null) {
			name = mc.level.getBlockState(b.getBlockPos()).getBlock().getName();
		} else if (hit instanceof net.minecraft.world.phys.EntityHitResult e) {
			// 1.3.6: at a piglin, the look key asks what you want from it (when the server has SayIt 1.3.6)
			if (com.spicesfire.sayitenglish.Barter.isPiglin(e.getEntity()) && ChallengeSession.current == null
					&& ClientPlatform.I.serverHasChannel(Packets.Wish.TYPE)) {
				ClientCompat.openScreen(mc, new BarterScreen(e.getEntity().getId()));
				return;
			}
			name = e.getEntity().getType().getDescription();
		}
		if (name == null) {
			message(net.minecraft.network.chat.Component.translatable("sayitenglish.look.nothing"), true);
			return;
		}
		String target = Words.inTarget(name);
		if (target == null || target.isEmpty()) {
			return;
		}
		// 1.3.3: in languages where it is always grammatical, a whole sentence: "This is a cow." / "That is a cow."
		// (farther than 5 blocks). Languages that need a gendered article (German, French …) keep the bare name.
		boolean far = mc.player != null && hit.getLocation().distanceTo(mc.player.getEyePosition()) > 5;
		String template = Words.ownText(far ? "sayitenglish.look.that" : "sayitenglish.look.this");
		if (template != null && template.contains("%s")) {
			String filled = String.format(java.util.Locale.ROOT, template,
					Words.learning().english() ? Words.withArticle(target) : target);
			target = KoreanParticles.resolve(filled);
		}
		String reading = Words.reading(target);
		String own = Words.local(name);
		StringBuilder line = new StringBuilder(target);
		if (!reading.isEmpty()) {
			line.append(" · ").append(reading);
		}
		if (!Words.gameIsTarget() && !own.equals(target)) {
			line.append("  (").append(own).append(")");
		}
		message(net.minecraft.network.chat.Component.literal(line.toString()).withStyle(net.minecraft.ChatFormatting.GOLD), true);
		Speaker.say(target, ChallengeSession.language);
	}

	/**
	 * A key's name for the panel. Some versions have no name for the keypad keys and show the raw
	 * "key.keyboard.321": those become "Num 1" (any other raw name becomes the answer number).
	 */
	private static String keyName(String shown, int number) {
		java.util.regex.Matcher m = java.util.regex.Pattern.compile("key\\.keyboard\\.(\\d+)").matcher(shown);
		if (m.matches()) {
			int code = Integer.parseInt(m.group(1));
			return code >= 320 && code <= 329 ? "Num " + (code - 320) : String.valueOf(number);
		}
		return shown.startsWith("key.") ? String.valueOf(number) : shown;
	}

	/** "Keypad 1-4" when the four answer keys share a name, else "A / B / C / D". */
	public static String answerKeysName() {
		String[] n = new String[4];
		for (int i = 0; i < 4; i++) {
			n[i] = answerKeys[i] == null ? String.valueOf(i + 1) : keyName(answerKeys[i].getTranslatedKeyMessage().getString(), i + 1);
		}
		String prefix = n[0].isEmpty() ? "" : n[0].substring(0, n[0].length() - 1);
		boolean same = true;
		for (int i = 0; i < 4; i++) {
			same &= n[i].equals(prefix + (i + 1));
		}
		return same ? prefix + "1-4" : String.join(" / ", n);
	}

	public static String typeKeyName() {
		return typeKey == null ? "Y" : typeKey.getTranslatedKeyMessage().getString();
	}

	public static String settingsKeyName() {
		return settingsKey == null ? "U" : settingsKey.getTranslatedKeyMessage().getString();
	}
}
