package com.spicesfire.sayitenglish.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import com.spicesfire.sayitenglish.ChallengeManager;
import com.spicesfire.sayitenglish.Compat;
import com.spicesfire.sayitenglish.Languages;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.locale.Language;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Turns what the server asks about into text: the words to say in the LANGUAGE BEING LEARNED and the same
 * thing in the player's own game language. Names come from the game's own language files (vanilla and every mod;
 * a mod without that language falls back to English), so modded items work too.
 */
public final class Words {
	private Words() {
	}

	private static final Random RANDOM = new Random();
	private static Language target;
	private static String targetCode;
	/** Does the game lack Minecraft's own file for the learned language? Warned once per language. */
	private static boolean filesMissing;
	private static String warned;

	/** What to show and what to say. {@code target} is what must be said; {@code nativeText} the player's language. */
	public record Prompt(String target, String nativeText, ItemStack icon, String focus, String template) {
		public Prompt {
			target = clean(target);
			nativeText = clean(nativeText);
			focus = clean(focus);
		}

		public Prompt(String target, String nativeText, ItemStack icon) {
			this(target, nativeText, icon, "", "");
		}
	}

	/** The language being learned (synced from the server). */
	public static Languages.Lang learning() {
		return Languages.of(ChallengeSession.language);
	}

	/**
	 * The learned language's Minecraft files, the chosen region laid over the main one (Spanish of Latin America:
	 * es_es, then es_mx), so a name the regional file lacks still comes out in the language.
	 */
	public static List<String> files(Languages.Lang l) {
		List<String> region = Languages.DIALECTS.get(l.code());
		String chosen = com.spicesfire.sayitenglish.Config.get().dialects.get(l.code());
		if (region == null || chosen == null || !region.contains(chosen) || l.mcFiles().contains(chosen)) {
			return l.mcFiles();
		}
		List<String> out = new java.util.ArrayList<>(l.mcFiles());
		out.add(chosen);
		return out;
	}

	/** The region chosen for this language (null: the main one). A map lookup only: called for every name read. */
	private static String dialect(Languages.Lang l) {
		return com.spicesfire.sayitenglish.Config.get().dialects.get(l.code());
	}

	/** Are names loaded for this language and region still the right ones? */
	private static boolean loadedFor(Languages.Lang l, String code, String region) {
		return l.code().equals(code) && java.util.Objects.equals(dialect(l), region);
	}

	private static String targetDialect, ownDialect;

	/** Reads every mod's names in the learned language now (at world join), not in the middle of a challenge. */
	public static void preload() {
		Language t = target();
		Languages.Lang l = learning();
		// one line for bug reports: did the learned language's names load, and does an item name come out in it?
		com.spicesfire.sayitenglish.SayIt.LOGGER.info("Learning {} (files {}, missing: {}): stone = '{}', item name = '{}'",
				l.code(), l.mcFiles(), filesMissing, t.getOrDefault("block.minecraft.stone"),
				inTarget(net.minecraft.world.item.Items.STONE));
		if (filesMissing && !l.code().equals(warned)) {
			// some launchers (often offline ones) only download English: then every name would stay English
			warned = l.code();
			SayItClient.message(Component.translatable("sayitenglish.chat.lang_files_missing",
					Component.translatable("sayitenglish.lang." + l.code())), false);
		}
		if (learning().code().equals("ja")) {
			Japanese.prepare();
		}
		// 1.3.7: the built-in voice of the language is asked for (or comes down, if the player agreed before)
		// while the speech model loads; languages without one are read by the computer's voices
		if (com.spicesfire.sayitenglish.Config.get().ttsEngine.equals("piper")) {
			Piper.prepare(l.code());
		}
	}

	/** Called when resources reload / the world is left. */
	public static void forget() {
		Teacher.forget();
		Piper.close();
		DownloadAsk.reset();
		Japanese.forgetFixes();
		target = null;
		targetCode = null;
		own = null;
		ownCode = null;
		english = null;
	}

	private static Language target() {
		Languages.Lang l = learning();
		if (target == null || !loadedFor(l, targetCode, targetDialect)) {
			// English first so names a mod never translated still have a value; a file this Minecraft version
			// lacks is simply skipped
			List<String> files = new java.util.ArrayList<>(List.of("en_us"));
			for (String f : files(l)) {
				if (!files.contains(f)) {
					files.add(f);
				}
			}
			var resources = Minecraft.getInstance().getResourceManager();
			target = ClientLanguage.loadFrom(resources, files, false);
			targetCode = l.code();
			targetDialect = dialect(l);
			filesMissing = !l.english() && l.mcFiles().stream()
					.noneMatch(f -> resources.getResource(Compat.mc("lang/" + f + ".json")).isPresent());
		}
		return target;
	}

	private static Language english;

	/**
	 * Has the item's name no translation in the learned language (a mod that only ships English)? Then the
	 * learned language's speech model has no chance with it, so it is not asked.
	 */
	public static boolean untranslated(String itemId) {
		Languages.Lang l = learning();
		Item item = ChallengeManager.item(itemId);
		if (l.english() || item == null) {
			return false;
		}
		if (english == null) {
			english = ClientLanguage.loadFrom(Minecraft.getInstance().getResourceManager(), List.of("en_us"), false);
		}
		Component name = new ItemStack(item).getHoverName();
		// by the item's own key when a mod made its shown name plain text
		String en = plainKey(name) != null ? in(english, name) : english.getOrDefault(item.getDescriptionId(), null);
		return en != null && en.equals(inTarget(item)) && !itemId.startsWith("minecraft:");
	}

	/**
	 * An item's name in the learned language. Normally its shown name (a translation key); when a mod turned item
	 * names into plain text (the language file says 'Stein' but the item says "Stone"), the item's own translation
	 * key is read instead, so such mods cannot keep names in English.
	 */
	public static String inTarget(Item item) {
		Component name = new ItemStack(item).getHoverName();
		// a translation, also one a mod wrapped with extra parts ("%s%s Chest" with quality stars): the game fills it
		// in the learned language. Only a name turned into plain text is read from the item's own key.
		if (name.getContents() instanceof TranslatableContents) {
			return inTarget(name);
		}
		String v = target().getOrDefault(item.getDescriptionId(), null);
		return v != null ? named(clean(noPlaceholders(v))) : inTarget(name);
	}

	/** 1.3.13: a German item, block or creature name is remembered, so its article can be shown (never a sentence). */
	private static String named(String name) {
		if ("de".equals(learning().code())) {
			German.seen(name);
		}
		return name;
	}

	/** Leftover format slots (%s, %1$s) of a translation read without its arguments are dropped. */
	static String noPlaceholders(String s) {
		return s.replaceAll("%(\\d+\\$)?[sd]", "").replaceAll("\\s{2,}", " ").trim();
	}

	/** The translation key of a plain name (one key, no arguments, nothing added), or null. */
	private static String plainKey(Component c) {
		return c.getSiblings().isEmpty() && c.getContents() instanceof TranslatableContents t && t.getArgs().length == 0
				? t.getKey() : null;
	}

	/**
	 * The component's text as a client in the learned language would see it, or {@code null} when that cannot be
	 * worked out safely right now (another thread asking for something more than a plain item name).
	 */
	public static String inTarget(Component c) {
		String s = in(target(), c);
		// 1.3.13: German item, block and creature names are remembered for their article
		if (s != null && c.getContents() instanceof TranslatableContents t && t.getKey().matches("(item|block|entity)\\..*")) {
			named(s);
		}
		return s;
	}

	private static final Object SWAP = new Object();
	/** The game's own language, remembered in case it is ever found swapped for one of ours. */
	private static Language real;

	/**
	 * Text of the component in the given language. A plain name (one translation key, nothing else) is looked up
	 * directly, which is safe on any thread. Anything else needs the game's language swapped for a moment: only on
	 * the render thread (mods like JEI build tooltips on worker threads, and a swap there would leak the learned
	 * language into the whole game), one swap at a time, always back to the game's real language.
	 */
	private static String in(Language lang, Component c) {
		if (c.getSiblings().isEmpty() && c.getContents() instanceof TranslatableContents t && t.getArgs().length == 0) {
			// nothing fills its format slots: a pack name written "%s Slime" would show the bare %s
			return clean(noPlaceholders(lang.getOrDefault(t.getKey())));
		}
		if (!Minecraft.getInstance().isSameThread()) {
			return null;
		}
		synchronized (SWAP) {
			Language previous = Language.getInstance();
			if (previous == target || previous == english || previous == lang) {
				previous = real != null ? real : previous;
			} else {
				real = previous;
			}
			Language.inject(lang);
			try {
				return clean(noPlaceholders(c.getString())); // slots a mod left unfilled
			} finally {
				Language.inject(previous);
			}
		}
	}

	/** A translation key's text in the learned language (immersion uses it), or null. */
	static String targetText(String key) {
		String v = target().getOrDefault(key, null);
		return v == null ? null : clean(noPlaceholders(v));
	}

	/**
	 * The component's text in the player's own language: as {@code getString()}, but with immersion on the learned
	 * names would come out in the learned language, which would give the answer away in a question.
	 */
	public static String local(Component c) {
		Language own = Immersion.base();
		if (own == null) {
			return noPlaceholders(c.getString());
		}
		String s = in(own, c);
		return s == null ? noPlaceholders(c.getString()) : s;
	}

	/** Is the game itself already in the learned language (then there is no separate "your language" line)? */
	public static boolean gameIsTarget() {
		String game = Minecraft.getInstance().getLanguageManager().getSelected();
		List<String> files = files(learning());
		return files.contains(game) || (learning().english() && game.startsWith("en_"));
	}

	public static Prompt word(String itemId) {
		Item item = ChallengeManager.item(itemId);
		if (item == null) {
			return new Prompt(itemId, itemId, ItemStack.EMPTY);
		}
		ItemStack stack = new ItemStack(item);
		Component name = stack.getHoverName();
		return new Prompt(inTarget(item), local(name), stack);
	}

	/** 1.3.6: names that are not counted in English ("three dirts" is not said): no counted sentence for them. */
	private static final java.util.Set<String> UNCOUNTED = java.util.Set.of("dirt", "sand", "red sand", "gravel", "glass", "stone",
			"cobblestone", "wheat", "string", "bread", "clay", "snow", "ice", "packed ice", "blue ice", "grass", "short grass",
			"netherrack", "obsidian", "gunpowder", "sugar", "bone meal", "redstone dust", "glowstone dust", "leather", "paper",
			"coal", "charcoal", "flint", "lava", "water", "mud", "moss block", "deepslate", "cobbled deepslate", "tuff", "granite",
			"diorite", "andesite", "calcite", "basalt", "blackstone", "soul sand", "soul soil", "end stone", "honeycomb", "slime ball",
			"rotten flesh", "kelp", "dried kelp", "sweet berries", "glow berries", "beetroot seeds", "wheat seeds", "melon seeds",
			"pumpkin seeds", "cocoa beans", "nether wart", "sugar cane", "bamboo", "scaffolding", "lapis lazuli", "quartz");

	/** English plural of an item name ("Oak Log" → "oak logs", "Block of Iron" → "blocks of iron"); null if not counted. */
	static String englishPlural(String name) {
		String n = name.toLowerCase(Locale.ROOT).trim();
		if (n.isEmpty() || UNCOUNTED.contains(n) || n.contains("'") || n.contains(" and ")) {
			return null;
		}
		int of = n.indexOf(" of ");
		if (of > 0) {
			String head = englishPlural(n.substring(0, of));
			return head == null ? null : head + n.substring(of);
		}
		int sp = n.lastIndexOf(' ');
		String last = n.substring(sp + 1), lead = n.substring(0, sp + 1);
		String plural;
		if (last.endsWith("s") || last.endsWith("x") || last.endsWith("z") || last.endsWith("ch") || last.endsWith("sh")) {
			plural = last + "es";
		} else if (last.endsWith("y") && last.length() > 1 && "aeiou".indexOf(last.charAt(last.length() - 2)) < 0) {
			plural = last.substring(0, last.length() - 1) + "ies";
		} else if (last.equals("leaf") || last.equals("loaf")) {
			plural = last.substring(0, last.length() - 1) + "ves";
		} else if (last.equals("sheep") || last.equals("fish") || last.equals("deer")) {
			plural = last;
		} else {
			plural = last + "s";
		}
		return lead + plural;
	}

	/**
	 * 1.3.6: "I picked up three oak logs." for a learned item picked up two to twelve at a time, in English (the
	 * number word and a regular plural); null where it cannot be said right.
	 */
	public static Prompt counted(String itemId, int count) {
		if (!learning().english() || count < 2 || count > 12) {
			return null;
		}
		Item item = ChallengeManager.item(itemId);
		String template = ownText("sayitenglish.count.pickup");
		String number = ownText("sayitenglish.n." + count);
		if (item == null || template == null || number == null) {
			return null;
		}
		String plural = englishPlural(inTarget(item));
		if (plural == null) {
			return null;
		}
		ItemStack stack = new ItemStack(item, count);
		return new Prompt(String.format(Locale.ROOT, template, number, plural), local(stack.getHoverName()) + " ×" + count, stack);
	}

	/** A short word to try a reading voice with (an apple, in the language being learned). */
	public static String voiceSample() {
		return word("minecraft:apple").target();
	}

	/** Other item names in the learned language — the "wrong answers" the restricted recognizer may pick instead. */
	public static List<String> otherWords(String exceptItemId, int count) {
		List<Item> items = new ArrayList<>();
		for (Item item : BuiltInRegistries.ITEM) {
			items.add(item);
		}
		Collections.shuffle(items, RANDOM);
		List<String> out = new ArrayList<>();
		for (Item item : items) {
			if (out.size() >= count) {
				break;
			}
			String id = ChallengeManager.itemId(item);
			if (!id.equals(exceptItemId) && !id.equals("minecraft:air")) {
				out.add(inTarget(item));
			}
		}
		return out;
	}

	/**
	 * Names of items in the same Pocket Dictionary group as this one (food, tools and armour, blocks, other): the
	 * player's learned words first, then others from the game, in random order. Not the item itself.
	 */
	static List<String> similarWords(String itemId, int count) {
		List<String> out = new ArrayList<>();
		for (String id : similarIds(itemId, count)) {
			out.add(inTarget(ChallengeManager.item(id)));
		}
		return out;
	}

	/** 1.3.8: the reading line is left out for a word the player knows (two reviews passed), unless the peek key is held. */
	public static boolean readingFaded(String itemId) {
		return com.spicesfire.sayitenglish.Config.get().fadeReadings && ChallengeSession.mastery(itemId) >= 2 && !SayItClient.peekHeld();
	}

	/**
	 * 1.3.8: a listening question: the asked item and three of the same kind whose names sound different, as item ids
	 * (shuffled). Null when the asked thing is not an item or there are not enough others.
	 */
	public static List<String> listenOptions(com.spicesfire.sayitenglish.Packets.Challenge c, Prompt p) {
		if (!itemKind(c.kind()) || ChallengeManager.item(c.subject()) == null) {
			return null;
		}
		List<String> out = new ArrayList<>();
		out.add(c.subject());
		java.util.Set<String> names = new java.util.HashSet<>();
		names.add(p.target().toLowerCase(Locale.ROOT));
		for (String id : similarIds(c.subject(), 12)) {
			if (out.size() >= 4) {
				break;
			}
			String name = inTarget(ChallengeManager.item(id));
			if (name != null && !name.isBlank() && names.add(name.toLowerCase(Locale.ROOT))) {
				out.add(id);
			}
		}
		if (out.size() < 4) {
			return null;
		}
		Collections.shuffle(out, RANDOM);
		return out;
	}

	/**
	 * 1.3.9: a reverse question: the asked item and three of the same kind whose names in the player's own language
	 * differ, as item ids (shuffled). Null when the asked thing is not an item or there are not enough others.
	 */
	public static List<String> reverseOptions(com.spicesfire.sayitenglish.Packets.Challenge c, Prompt p) {
		if (!itemKind(c.kind()) || ChallengeManager.item(c.subject()) == null || p.nativeText().isBlank()
				|| p.target().equalsIgnoreCase(p.nativeText())) { // spelled the same in both languages: it would show its own answer
			return null;
		}
		List<String> out = new ArrayList<>();
		out.add(c.subject());
		java.util.Set<String> names = new java.util.HashSet<>();
		names.add(p.nativeText().toLowerCase(Locale.ROOT));
		for (String id : similarIds(c.subject(), 12)) {
			if (out.size() >= 4) {
				break;
			}
			String name = word(id).nativeText();
			if (name != null && !name.isBlank() && names.add(name.toLowerCase(Locale.ROOT))) {
				out.add(id);
			}
		}
		if (out.size() < 4) {
			return null;
		}
		Collections.shuffle(out, RANDOM);
		return out;
	}

	/** Ids of items in the same Pocket Dictionary group as this one, learned words first. Not the item itself. */
	static List<String> similarIds(String itemId, int count) {
		int group = DictionaryScreen.groupOf(itemId);
		List<String> learned = new ArrayList<>(ChallengeSession.words);
		Collections.shuffle(learned, RANDOM);
		List<Item> others = new ArrayList<>();
		for (Item item : BuiltInRegistries.ITEM) {
			others.add(item);
		}
		Collections.shuffle(others, RANDOM);
		List<String> ids = new ArrayList<>(learned);
		for (Item item : others) {
			ids.add(ChallengeManager.itemId(item));
		}
		List<String> out = new ArrayList<>();
		java.util.Set<String> seen = new java.util.HashSet<>();
		for (String id : ids) {
			if (out.size() >= count) {
				break;
			}
			if (id.equals(itemId) || id.equals("minecraft:air") || !seen.add(id) || untranslated(id)
					|| DictionaryScreen.groupOf(id) != group) {
				continue;
			}
			if (ChallengeManager.item(id) != null) {
				out.add(id);
			}
		}
		return out;
	}

	/** Every sentence of the learned language (for the restricted recognizer's "wrong answers"). */
	public static List<String> otherSentences(String except) {
		List<String> out = new ArrayList<>();
		Language t = target();
		for (String stem : new String[] {"sleep", "fish", "breed", "trade", "enchant", "nether", "end", "overworld",
				"hurt", "rain", "night", "day"}) {
			for (int i = 0; t.has("sayitenglish.s." + stem + "." + i); i++) {
				String s = t.getOrDefault("sayitenglish.s." + stem + "." + i, "");
				if (!s.equals(except)) {
					out.add(s);
				}
			}
		}
		return out;
	}

	/**
	 * A name as a person would say it: resource packs that add icons to item names (Vanilla Tweaks' "Hunger Preview"
	 * puts private-use characters and colour codes in them) would otherwise have to be
	 * read out. Colour codes, private-use and control characters go, then the brackets they leave empty. Never empty:
	 * if nothing is left, the original stays.
	 */
	public static String clean(String s) {
		if (s == null || s.isEmpty()) {
			return s;
		}
		StringBuilder b = new StringBuilder(s.length());
		for (int i = 0; i < s.length(); ) {
			int cp = s.codePointAt(i);
			i += Character.charCount(cp);
			if (cp == 0xA7) {
				if (i < s.length()) {
					i += Character.charCount(s.codePointAt(i)); // "§f": the code letter goes with it
				}
				continue;
			}
			int type = Character.getType(cp);
			if (type == Character.PRIVATE_USE || type == Character.CONTROL || type == Character.UNASSIGNED) {
				continue;
			}
			b.appendCodePoint(cp);
		}
		String out = b.toString().replaceAll("[(\\[{]\\s*[)\\]}]", "").replaceAll("\\s{2,}", " ").trim();
		return KoreanParticles.resolve(out.isEmpty() ? s : out);
	}

	/** How a text is read (pinyin, furigana + romaji, Latin letters for Cyrillic and Hangul), or "" when it needs none. */
	public static String reading(String text) {
		String r = Romanizer.of(text, learning().code());
		return r == null ? "" : r;
	}

	/** Can this kind of challenge be asked as a multiple-choice question? */
	public static boolean quizKind(String kind) {
		return kind.equals("quiz");
	}

	/**
	 * Four answers to pick from, the right one among them (shuffled). Wrong sentences keep the same sentence with
	 * another item's name, so the player has to know the word, not just the sentence. Null when there are not
	 * enough different answers.
	 */
	public static List<String> quizOptions(com.spicesfire.sayitenglish.Packets.Challenge c, Prompt p) {
		List<String> pool = new ArrayList<>();
		if (c.kind().equals("sentence")) {
			if (!p.template().isEmpty()) {
				String except = c.arg().startsWith("item:") ? c.arg().substring(5) : "";
				for (String name : otherWords(except, 12)) {
					pool.add(KoreanParticles.resolve(String.format(Locale.ROOT, p.template(), learning().english() ? withArticle(name) : name)));
				}
			} else {
				for (String s : otherSentences(p.target())) {
					if (!s.contains("%")) {
						pool.add(s);
					}
				}
			}
		} else {
			pool.addAll(alternatives(c, p.target()));
		}
		Collections.shuffle(pool, RANDOM);
		if (itemKind(c.kind())) {
			// 1.3.2: wrong answers of the same kind first (food for food, tools for tools, blocks for blocks), the
			// player's own learned words before others, so the picture alone does not give the answer away
			pool.addAll(0, similarWords(c.subject(), 6));
		}
		List<String> out = new ArrayList<>();
		out.add(p.target());
		for (String s : pool) {
			if (out.size() >= 4) {
				break;
			}
			if (s != null && !s.isBlank() && out.stream().noneMatch(o -> o.equalsIgnoreCase(s))) {
				out.add(s);
			}
		}
		if (out.size() < 4) {
			return null;
		}
		Collections.shuffle(out, RANDOM);
		return out;
	}

	/** What a challenge asks for, by its kind. */
	public static Prompt prompt(com.spicesfire.sayitenglish.Packets.Challenge c) {
		return switch (c.kind()) {
			case "sentence" -> sentence(c.subject(), c.arg());
			case "number" -> number(c.subject(), c.arg());
			case "color" -> color(c.subject(), c.arg());
			case "biome" -> biome(c.subject());
			case "mob" -> mob(c.subject(), c.arg());
			default -> word(c.subject());
		};
	}

	/** Is it a single item name (asked like a word, checked for a missing translation)? */
	public static boolean itemKind(String kind) {
		return switch (kind) {
			case "word", "review", "practice", "race", "quiz", "block", "trade", "barter" -> true;
			default -> false;
		};
	}

	/** The "wrong answers" for the restricted recognizer, by kind. */
	public static List<String> alternatives(com.spicesfire.sayitenglish.Packets.Challenge c, String target) {
		Language t = target();
		List<String> out = new ArrayList<>();
		switch (c.kind()) {
			case "sentence" -> {
				return otherSentences(target);
			}
			case "mob" -> {
				return otherCreatures(c.subject(), 40);
			}
			case "number" -> {
				for (int n = 1; n <= 12; n++) {
					String w = t.getOrDefault("sayitenglish.n." + n, "");
					if (!w.isEmpty() && !w.equals(target)) {
						out.add(w);
					}
				}
			}
			case "color" -> {
				for (String col : new String[] {"white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
						"light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black"}) {
					String w = t.getOrDefault("color.minecraft." + col, "");
					if (!w.isEmpty() && !w.equals(target)) {
						out.add(w);
					}
				}
			}
			default -> {
				return otherWords(c.subject(), 40);
			}
		}
		return out;
	}

	/** How many: the number word in the learned language; "3 × Apple" in the player's language. */
	public static Prompt number(String n, String arg) {
		ItemStack icon = ItemStack.EMPTY;
		String local = n;
		Item item = arg.startsWith("item:") ? ChallengeManager.item(arg.substring(5)) : null;
		if (item != null) {
			icon = new ItemStack(item, Math.max(1, Math.min(64, parse(n))));
			local = n + " × " + local(new ItemStack(item).getHoverName());
		}
		return new Prompt(target().getOrDefault("sayitenglish.n." + n, n), local, icon);
	}

	/** A colour: Minecraft's own colour names ("color.minecraft.red"), shown with the coloured item. */
	public static Prompt color(String color, String arg) {
		ItemStack icon = ItemStack.EMPTY;
		Item item = arg.startsWith("item:") ? ChallengeManager.item(arg.substring(5)) : null;
		if (item != null) {
			icon = new ItemStack(item);
		}
		Component name = Component.translatable("color.minecraft." + color);
		return new Prompt(inTarget(name), local(name), icon);
	}

	/**
	 * A creature's name by its translation key ("entity.minecraft.cow", "cobblemon.species.pikachu.name"), shown with
	 * its spawn egg (a Poke Ball for a Pokemon, a name tag otherwise).
	 */
	public static Prompt mob(String key, String type) {
		Component name = Component.translatable(key);
		Item icon = null;
		Identifier id = Identifier.tryParse(type);
		if (id != null) {
			icon = ChallengeManager.item(id.getNamespace() + ":" + id.getPath() + "_spawn_egg");
			if (icon == null && key.contains(".species.")) {
				icon = ChallengeManager.item(id.getNamespace() + ":poke_ball");
			}
		}
		return new Prompt(inTarget(name), local(name),
				new ItemStack(icon == null ? net.minecraft.world.item.Items.NAME_TAG : icon));
	}

	/** Has a creature's name no translation in the learned language (a mod that only ships English)? */
	public static boolean untranslatedKey(String key) {
		Languages.Lang l = learning();
		if (l.english() || key.startsWith("entity.minecraft.")) {
			return false;
		}
		String t = target().getOrDefault(key, key);
		if (t.equals(key)) {
			return true;
		}
		if (english == null) {
			english = ClientLanguage.loadFrom(Minecraft.getInstance().getResourceManager(), List.of("en_us"), false);
		}
		return t.equals(english.getOrDefault(key, key));
	}

	/** Other creature names in the learned language (wrong answers for the restricted recognizer). */
	private static List<String> otherCreatures(String exceptKey, int count) {
		List<net.minecraft.world.entity.EntityType<?>> types = new ArrayList<>();
		for (net.minecraft.world.entity.EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
			if (type.getCategory() != net.minecraft.world.entity.MobCategory.MISC) {
				types.add(type);
			}
		}
		Collections.shuffle(types, RANDOM);
		List<String> out = new ArrayList<>();
		for (net.minecraft.world.entity.EntityType<?> type : types) {
			if (out.size() >= count) {
				break;
			}
			if (!type.getDescriptionId().equals(exceptKey)) {
				out.add(inTarget(type.getDescription()));
			}
		}
		return out;
	}

	/** A biome's name ("biome.minecraft.desert"), shown with a map. */
	public static Prompt biome(String id) {
		Identifier key = Identifier.tryParse(id);
		String lang = key == null ? id : "biome." + key.getNamespace() + "." + key.getPath();
		Component name = Component.translatable(lang);
		return new Prompt(inTarget(name), local(name), new ItemStack(net.minecraft.world.item.Items.FILLED_MAP));
	}

	private static int parse(String n) {
		try {
			return Integer.parseInt(n);
		} catch (NumberFormatException e) {
			return 1;
		}
	}

	/** The learned language's own files only, without the English fallback {@link #target()} has. */
	private static Language own;
	private static String ownCode;

	/**
	 * Does the learned language itself have this sentence? Action sentences and modpack sentences (/sayit ask) are
	 * translated language by language: an English text must never be asked as Spanish just because it is the fallback.
	 */
	public static boolean hasSentence(String stem, String arg) {
		return !variants(own(), stem, arg).isEmpty();
	}

	/** A text of the learned language's own files (no English fallback), or null when that language has none. */
	public static String ownText(String key) {
		Language l = own();
		return l.has(key) ? l.getOrDefault(key, key) : null;
	}

	private static Language own() {
		Languages.Lang l = learning();
		if (own == null || !loadedFor(l, ownCode, ownDialect)) {
			own = ClientLanguage.loadFrom(Minecraft.getInstance().getResourceManager(), files(l), false);
			ownCode = l.code();
			ownDialect = dialect(l);
		}
		return own;
	}

	/**
	 * The stem's numbered variants that can be shown with this argument: without a thing to name (/sayit ask with no
	 * item) only the texts without %s, so no sentence ever shows a raw "%s" or a hole.
	 */
	private static List<String> variants(Language t, String stem, String arg) {
		String base = "sayitenglish.s." + stem + ".";
		boolean named = arg != null && !arg.isEmpty();
		List<String> keys = new ArrayList<>();
		for (int i = 0; t.has(base + i); i++) {
			if (named || !t.getOrDefault(base + i, "").contains("%")) {
				keys.add(base + i);
			}
		}
		return keys;
	}

	/** A sentence: one of the stem's variants, filled with the learned-language / native name of the argument. */
	public static Prompt sentence(String stem, String arg) {
		Language t = target();
		// the variants of the learned language itself: with the English fallback under it, a modpack's third English
		// text would be asked as Spanish when only two were translated
		List<String> keys = variants(own(), stem, arg);
		if (keys.isEmpty()) {
			keys = variants(t, stem, arg);
		}
		String key = keys.isEmpty() ? "sayitenglish.s." + stem + ".0" : keys.get(RANDOM.nextInt(keys.size()));
		Component thing = null;
		Item thingItem = null;
		ItemStack icon = ItemStack.EMPTY;
		if (arg.startsWith("item:")) {
			Item item = ChallengeManager.item(arg.substring(5));
			if (item != null) {
				icon = new ItemStack(item);
				thing = icon.getHoverName();
				thingItem = item;
			}
		} else if (arg.startsWith("entity:")) {
			Identifier id = Identifier.tryParse(arg.substring(7));
			if (id != null) {
				//? if >=1.21.2 {
				EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getValue(id);
				//?} else {
				/*EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(id);
				*///?}
				thing = type.getDescription();
			}
		}
		String said;
		String local;
		String focus = "";
		String template = "";
		if (thing != null) {
			String name = thingItem != null ? inTarget(thingItem) : inTarget(thing);
			focus = learning().english() ? withArticle(name) : name;
			template = t.getOrDefault(key, key);
			said = String.format(Locale.ROOT, template, focus);
			local = local(Component.translatable(key, thing));
		} else {
			said = t.getOrDefault(key, key);
			local = local(Component.translatable(key));
		}
		return new Prompt(said, local, icon, focus, template);
	}

	/** Furnace materials that take no article in English ("I made glass", not "a glass"). */
	private static final java.util.Set<String> NO_ARTICLE = java.util.Set.of("glass", "charcoal", "stone", "smooth stone",
			"smooth sandstone", "smooth red sandstone", "smooth basalt", "netherite scrap");

	/** "Wooden Pickaxe" → "a wooden pickaxe"; "Oak Planks" → "oak planks"; "Apple" → "an apple"; "Glass" → "glass". */
	static String withArticle(String name) {
		String n = name.toLowerCase(Locale.ROOT);
		if (n.endsWith("s") && !n.endsWith("ss") || NO_ARTICLE.contains(n) || n.endsWith("terracotta")) {
			return n;
		}
		return ("aeiou".indexOf(n.isEmpty() ? 'x' : n.charAt(0)) >= 0 ? "an " : "a ") + n;
	}
}
